package studio.iauniversal

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class Turn(val user:Boolean,val text:String)
data class Studio(val name:String,val subtitle:String,val icon:ImageVector,val available:Boolean=false)
private val studios=listOf(
 Studio("Modelagem 3D","Importar, inspecionar e animar GLB",Icons.Default.ViewInAr,true),
 Studio("Imagens","Análise neural e edição local",Icons.Default.Image,true),
  Studio("Música","Composição e produção",Icons.Default.MusicNote),
 Studio("Voz","Transcrição e síntese",Icons.Default.Mic),
 Studio("Vídeo","Geração e edição",Icons.Default.Movie),
 Studio("Código","Assistência por Qwen local",Icons.Default.Code,true),
 Studio("Documentos","OCR, texto e PDF",Icons.Default.Description,true)
)
class UniversalModel(app:Application):AndroidViewModel(app){
 private val ctx=app.applicationContext
 private val prefs=ctx.getSharedPreferences("universal",Context.MODE_PRIVATE)
 var turns by mutableStateOf(loadHistory()); private set
 var busy by mutableStateOf(false); private set
 var status by mutableStateOf(""); private set
 var files by mutableStateOf(listFiles()); private set
 private var engine:Engine?=null
 private var conversation:Conversation?=null
 private var job:Job?=null
 private fun loadHistory():List<Turn> = runCatching{
  val a=JSONArray(prefs.getString("history","[]")); (0 until a.length()).map{ val o=a.getJSONObject(it);Turn(o.getBoolean("user"),o.getString("text")) }
 }.getOrDefault(emptyList())
 private fun save(){prefs.edit().putString("history",JSONArray().apply{turns.forEach{put(JSONObject().put("user",it.user).put("text",it.text))}}.toString()).apply()}
 internal fun dir() =File(ctx.filesDir,"exports").apply{mkdirs()}
 private fun listFiles()=dir().listFiles()?.filter{it.isFile && !it.name.endsWith(".part")}?.sortedByDescending{it.lastModified()}?:emptyList()
 private fun modelFile():File{
  val file=File(ctx.filesDir,"qwen.litertlm")
  val hash=ctx.assets.open("qwen.sha256").bufferedReader().use{it.readText().trim().substringBefore(" ")}
  val marker=File(ctx.filesDir,"qwen.verified")
  if(file.exists()&&marker.exists()&&marker.readText()==hash)return file
  val partial=File(ctx.filesDir,"qwen.part")
  partial.delete()
  val size=ctx.assets.openFd("qwen.litertlm").use{it.length}
  check(StatFs(ctx.filesDir.path).availableBytes>size+128L*1024*1024){"Espaço insuficiente para preparar o modelo incorporado."}
  val digest=MessageDigest.getInstance("SHA-256")
  try{
   ctx.assets.open("qwen.litertlm").use{src->partial.outputStream().use{dst->
    val b=ByteArray(1024*1024);while(true){val n=src.read(b);if(n<0)break;digest.update(b,0,n);dst.write(b,0,n)}
   }}
   check(digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==hash){"Integridade do modelo inválida."}
   file.delete();check(partial.renameTo(file));marker.writeText(hash)
  }finally{partial.delete()}
  return file
 }
 fun newChat(){
  if(busy)return
  conversation?.close();conversation=null;turns=emptyList();save();status=""
 }
 fun send(text:String){
  if(busy||text.isBlank())return
  val old=turns
  turns=turns+Turn(true,text)+Turn(false,"");busy=true;status="Preparando motor local…";save()
  job=viewModelScope.launch{
   try{
    withContext(Dispatchers.IO){
     if(engine==null){val e=Engine(EngineConfig(modelPath=modelFile().path,backend=Backend.CPU(),cacheDir=ctx.cacheDir.path));try{e.initialize();engine=e}catch(t:Throwable){e.close();throw t}}
     if(conversation==null){
      val history=old.filter{it.text.isNotBlank()}.takeLast(6).map{if(it.user) Message.user(it.text.take(1800)) else Message.model(it.text.take(1800))}
      conversation=engine!!.createConversation(ConversationConfig(systemInstruction=Contents.of("Você é IA Universal, assistente útil. Responda no idioma do usuário; seja preciso e não invente informações."),initialMessages=history))
     }
     withContext(Dispatchers.Main){status="Gerando resposta local…"}
     conversation!!.sendMessageAsync(text).collect{chunk->
      withContext(Dispatchers.Main){turns=turns.dropLast(1)+Turn(false,turns.last().text+chunk.toString())}
     }
    }
    status="Resposta concluída"
   }catch(e:CancellationException){status="Interrompido";throw e}
   catch(e:Exception){status="Falha no motor local: "+(e.message?:"erro desconhecido");conversation?.close();conversation=null}
   finally{busy=false;save()}
  }
 }
 fun cancel(){job?.cancel()}
 fun export(source:File,uri:Uri){viewModelScope.launch{try{withContext(Dispatchers.IO){ctx.contentResolver.openOutputStream(uri)?.use{out->source.inputStream().use{it.copyTo(out)}}?:error("Destino indisponível")};status="Arquivo exportado"}catch(e:Exception){status="Falha ao exportar: "+e.message}}}
 fun refreshLibrary(){files=listFiles()}
 fun saveConversation(){try{File(dir(),"conversa-"+System.currentTimeMillis()+".txt").writeText(turns.joinToString("\n\n"){(if(it.user)"Você: " else "IA: ")+it.text});files=listFiles();status="Conversa salva na biblioteca"}catch(e:Exception){status="Falha ao salvar: "+e.message}}
 override fun onCleared(){job?.cancel();super.onCleared()}
}
class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{val dark=isSystemInDarkTheme();MaterialTheme(colorScheme=if(dark) darkColorScheme(primary=Color(0xFFB5CAFF),background=Color(0xFF101012),surface=Color(0xFF1C1C1E)) else lightColorScheme(primary=Color(0xFF1458B8),background=Color(0xFFF2F2F7),surface=Color.White)){UniversalApp()}}}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun UniversalApp(vm:UniversalModel=viewModel()){
 var tab by remember{mutableIntStateOf(0)}
 var draft by remember{mutableStateOf("")}
 var studio by remember{mutableStateOf<Studio?>(null)}
 var export by remember{mutableStateOf<File?>(null)}
 val saver=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->if(uri!=null)export?.let{vm.export(it,uri)}}
 val titles=listOf("Assistente","Criar","Projetos","Biblioteca","Ajustes")
 val icons=listOf(Icons.Default.AutoAwesome,Icons.Default.AddCircleOutline,Icons.Default.Folder,Icons.Default.Collections,Icons.Default.Settings)
 Scaffold(topBar={TopAppBar(title={Column{Text(if(tab==1&&studio!=null)studio!!.name else titles[tab],fontWeight=FontWeight.Bold);Text("IA UNIVERSAL",fontSize=11.sp,letterSpacing=2.sp,color=MaterialTheme.colorScheme.primary)}},navigationIcon={if(tab==1&&studio!=null)IconButton(onClick={studio=null}){Icon(Icons.Default.ArrowBack,"Voltar")}},actions={if(tab==0){IconButton(enabled=!vm.busy,onClick={vm.saveConversation()}){Icon(Icons.Default.Save,"Salvar conversa")};IconButton(enabled=!vm.busy,onClick={vm.newChat()}){Icon(Icons.Default.Edit,"Nova conversa")}}})},bottomBar={NavigationBar{titles.forEachIndexed{i,title->NavigationBarItem(selected=tab==i,onClick={tab=i;studio=null},icon={Icon(icons[i],title)},label={Text(title,fontSize=10.sp)})}}}){padding->
 Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp).imePadding()){
 if(vm.status.isNotBlank())Text(vm.status,Modifier.padding(vertical=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
 if(vm.busy){LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick={vm.cancel()}){Text("Interromper")}}
 when(tab){
 0->{
  LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=16.dp)){
   if(vm.turns.isEmpty())item{Column(Modifier.fillMaxWidth().padding(vertical=30.dp),horizontalAlignment=Alignment.CenterHorizontally){Icon(Icons.Default.AutoAwesome,null,Modifier.size(44.dp),tint=MaterialTheme.colorScheme.primary);Spacer(Modifier.height(14.dp));Text("O que vamos criar?",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold);Text("Qwen • execução no dispositivo",color=MaterialTheme.colorScheme.onSurfaceVariant)}}
   items(vm.turns){turn->Row(Modifier.fillMaxWidth(),horizontalArrangement=if(turn.user)Arrangement.End else Arrangement.Start){Surface(color=if(turn.user)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(20.dp),modifier=Modifier.widthIn(max=320.dp)){Text(turn.text.ifBlank{"…"},Modifier.padding(14.dp))}}}
  }
  Row(Modifier.fillMaxWidth().padding(bottom=10.dp),verticalAlignment=Alignment.CenterVertically){OutlinedTextField(draft,{draft=it},Modifier.weight(1f),placeholder={Text("Escreva sua ideia…")},shape=RoundedCornerShape(24.dp),maxLines=5);IconButton(enabled=!vm.busy&&draft.isNotBlank(),onClick={vm.send(draft);draft=""}){Icon(Icons.Default.Send,"Enviar")}}
 }
 1->{
  val selected=studio
  if(selected==null)LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(vertical=12.dp)){items(studios.filter{it.available}){s->Card(onClick={studio=s},shape=RoundedCornerShape(20.dp)){Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically){Icon(s.icon,null,Modifier.size(30.dp),tint=MaterialTheme.colorScheme.primary);Column(Modifier.weight(1f).padding(horizontal=15.dp)){Text(s.name,fontWeight=FontWeight.SemiBold);Text(s.subtitle,style=MaterialTheme.typography.bodySmall);Text("Local",style=MaterialTheme.typography.labelSmall)};Icon(Icons.Default.ChevronRight,null)}}}}
  else if(selected.name=="Modelagem 3D"){GlbStudio(vm::dir,vm::refreshLibrary)}else if(selected.name=="Imagens" || selected.name=="Documentos"){LocalVisionStudio(selected.name=="Documentos",vm::dir,vm::refreshLibrary)}else if(selected.name=="Código"){Text("Use o assistente local para gerar e revisar código.");Button(onClick={tab=0;draft="Ajude-me a programar: "}){Text("Abrir assistente")}}
  else{Text("Motor ainda não integrado",style=MaterialTheme.typography.headlineSmall);Text("Não há geração disponível neste módulo. Nenhum resultado será simulado.")}
 }
 2->{Text("Projetos",style=MaterialTheme.typography.headlineMedium);Text("Organização por projeto e versões ainda pendentes. As criações atuais ficam na Biblioteca.");TextButton(onClick={tab=3}){Text("Abrir biblioteca")}}
 3->{LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){if(vm.files.isEmpty())item{Text("Nenhum arquivo criado ainda.",Modifier.padding(20.dp))};items(vm.files){f->Card{Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.InsertDriveFile,null);Column(Modifier.weight(1f).padding(horizontal=12.dp)){Text(f.name);Text("${f.length()/1024} KB",style=MaterialTheme.typography.bodySmall)};IconButton(onClick={export=f;saver.launch(f.name)}){Icon(Icons.Default.FileDownload,"Exportar")}}}}}}
 4->Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text("Motor local",style=MaterialTheme.typography.titleLarge);Text("Qwen 2.5 1.5B • CPU • incorporado no build com pesos. A primeira abertura prepara o arquivo local, sem download.")
  DeviceDiagnostics()
  HorizontalDivider();Text("Privacidade");Text("Histórico e arquivos ficam no armazenamento privado. Nenhum cadastro ou serviço pago obrigatório.")
 }
 }
 }
 }
}
