package studio.iauniversal

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

@Composable fun DeviceDiagnostics(){
 val ctx=LocalContext.current
 val am=ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
 val info=ActivityManager.MemoryInfo().also{am.getMemoryInfo(it)}
 fun gib(n:Long)=String.format(java.util.Locale.ROOT,"%.2f GiB",n/1073741824.0)
 HorizontalDivider()
 Text("Dispositivo",style=MaterialTheme.typography.titleLarge)
 Text(Build.MANUFACTURER+" "+Build.MODEL)
 Text("RAM física: "+gib(info.totalMem))
 Text("RAM disponível: "+gib(info.availMem))
 Text("Armazenamento livre: "+gib(StatFs(ctx.filesDir.path).availableBytes))
 Text("Arquitetura: "+Build.SUPPORTED_ABIS.joinToString())
 Text("Motor conversacional: CPU. Nenhum serviço externo.")
}

@Composable fun GlbStudio(directory:()->File,refresh:()->Unit){
 val ctx=LocalContext.current
 val scope=rememberCoroutineScope()
 var glb by remember{mutableStateOf<LocalGlb?>(null)}
 var points by remember{mutableStateOf<List<FloatArray>>(emptyList())}
 var yaw by remember{mutableFloatStateOf(.5f)}
 var pitch by remember{mutableFloatStateOf(.25f)}
 var scale by remember{mutableFloatStateOf(1f)}
 var status by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var kind by remember{mutableStateOf("rotation")}
 var duration by remember{mutableFloatStateOf(4f)}
 var amplitude by remember{mutableFloatStateOf(.5f)}
 var job by remember{mutableStateOf<Job?>(null)}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
  if(uri!=null && !busy){
   busy=true;status="Validando arquivo…"
   job=scope.launch{
    try{
     val loaded=withContext(Dispatchers.IO){
      val bytes=ctx.contentResolver.openInputStream(uri)?.use{input->
       val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(65536)
       while(true){ensureActive();val n=input.read(buffer);if(n<0)break;require(out.size().toLong()+n<=LocalGlb.MAX_BYTES){"GLB maior que 96 MiB"};out.write(buffer,0,n)}
       out.toByteArray()
      }?:error("Arquivo indisponível")
      val asset=LocalGlb.parse(bytes);asset to asset.sampleVertices()
     }
     glb=loaded.first;points=loaded.second;status="Modelo importado"
    }catch(e:CancellationException){status="Cancelado";throw e}catch(e:Exception){status=e.message?:"Falha ao importar"}finally{busy=false}
   }
  }
 }
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text("Estúdio 3D",style=MaterialTheme.typography.headlineMedium)
  Text("Importe uma malha GLB existente. Inspecione os vértices e adicione movimentos globais reais. Reconstrução neural de imagens e rigging automático não estão disponíveis nesta versão.")
  OutlinedButton(enabled=!busy,onClick={picker.launch(arrayOf("*/*"))},modifier=Modifier.fillMaxWidth()){Text("Importar GLB")}
  val model=glb
  if(model!=null){
   Text("Malhas: "+model.meshCount+"   Materiais: "+model.materialCount+"   Esqueletos: "+model.skinCount+"   Clips: "+model.animationCount)
   if(points.isNotEmpty()){
    val centered=remember(points){
     val mins=FloatArray(3){axis->points.minOf{it[axis]}};val maxs=FloatArray(3){axis->points.maxOf{it[axis]}}
     val extent=(0..2).maxOf{(maxs[it]-mins[it]).toDouble()}.coerceAtLeast(0.00001).toFloat()
     points.map{p->FloatArray(3){axis->(p[axis]-(mins[axis]+maxs[axis])/2)/extent}}
    }
    Canvas(Modifier.fillMaxWidth().height(260.dp).background(Color(0xFF18181C),RoundedCornerShape(16.dp)).pointerInput(Unit){detectDragGestures{change,drag->change.consume();yaw+=drag.x*.012f;pitch=(pitch+drag.y*.012f).coerceIn(-1.5f,1.5f)}}){
     val s=min(size.width,size.height)*.76f*scale
     for(p in centered){
      val x=p[0]*cos(yaw)-p[2]*sin(yaw);val z=p[0]*sin(yaw)+p[2]*cos(yaw)
      val y=p[1]*cos(pitch)-z*sin(pitch)
      drawCircle(Color(0xFFB5CAFF),1.6f,Offset(size.width/2+x*s,size.height/2-y*s))
     }
    }
    Text("Inspeção de vértices locais • não renderiza materiais, hierarquia ou skinning.",style=MaterialTheme.typography.bodySmall)
    Text("Zoom");Slider(value=scale,onValueChange={scale=it},valueRange=.5f..2f)
   }else Text("Prévia indisponível para os accessors deste arquivo. Exportação de movimentos continua possível.")
   Text("Movimento global",style=MaterialTheme.typography.titleLarge)
   listOf("rotation" to "Rotação 360°","bounce" to "Salto","sway" to "Oscilação").forEach{(k,label)->Row{RadioButton(selected=kind==k,onClick={kind=k},enabled=!busy);Text(label,Modifier.padding(top=14.dp))}}
   Text("Duração: "+String.format(java.util.Locale.ROOT,"%.1f s",duration));Slider(value=duration,onValueChange={duration=it},valueRange=1f..15f,enabled=!busy)
   if(kind!="rotation"){Text("Amplitude: "+String.format(java.util.Locale.ROOT,"%.2f",amplitude));Slider(value=amplitude,onValueChange={amplitude=it},valueRange=.05f..2f,enabled=!busy)}
   Button(enabled=!busy,onClick={
    busy=true;status="Escrevendo clip GLB…"
    val k=kind;val d=duration;val a=amplitude
    job=scope.launch{
     try{
      val name=withContext(Dispatchers.IO){
       val data=model.animated("Universal "+k,k,d,a);ensureActive()
       val dest=File(directory(),"animado-"+System.currentTimeMillis()+".glb");val part=File(dest.path+".part")
       try{part.writeBytes(data);check(part.renameTo(dest));dest.name}finally{part.delete()}
      }
      refresh();status="Salvo na Biblioteca: "+name
     }catch(e:CancellationException){status="Cancelado";throw e}catch(e:Exception){status=e.message?:"Falha na exportação"}finally{busy=false}
    }
   },modifier=Modifier.fillMaxWidth()){Text("Criar clip e salvar GLB")}
  }
  if(busy){LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick={job?.cancel()}){Text("Cancelar")}}
  if(status.isNotBlank())Text(status)
 }
}
