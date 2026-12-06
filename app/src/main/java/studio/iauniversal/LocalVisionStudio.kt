package studio.iauniversal
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import java.io.File

@Composable
fun LocalVisionStudio(documents:Boolean, directory:()->File, refresh:()->Unit){
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 var original by remember {mutableStateOf<Bitmap?>(null)}
 var edited by remember {mutableStateOf<Bitmap?>(null)}
 var text by remember {mutableStateOf("")}
 var labels by remember {mutableStateOf("")}
 var status by remember {mutableStateOf("")}
 var busy by remember {mutableStateOf(false)}
 var task by remember {mutableStateOf<Job?>(null)}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
  if(uri!=null&&!busy){
   busy=true; status="Abrindo imagem…"
   task=scope.launch{
    try{
     val bitmap=withContext(Dispatchers.IO){
      val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
      context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
      require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem inválida"}
      var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2048)sample*=2
      val opts=BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888}
      context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,opts)}?:error("Não foi possível ler a imagem")
     }
     original=bitmap;edited=bitmap;text="";labels="";status="Imagem pronta"
    }catch(e:CancellationException){throw e}catch(e:Exception){status=e.message?:"Falha ao abrir"}finally{busy=false}
   }
  }
 }
 fun execute(action:suspend ()->String){
  if(busy)return
  busy=true;status="Processando localmente…"
  task=scope.launch{try{status=action()}catch(e:CancellationException){status="Cancelado";throw e}catch(e:Exception){status=e.message?:"Falha"}finally{busy=false}}
 }
 Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text(if(documents)"Leitor de documentos" else "Estúdio de imagem",style=MaterialTheme.typography.headlineSmall)
  Text("Reconhecimento neural incorporado. Os arquivos não são enviados a um servidor.")
  OutlinedButton(enabled=!busy,onClick={picker.launch("image/*")},modifier=Modifier.fillMaxWidth()){Text("Selecionar imagem")}
  edited?.let{bmp->
   Image(bmp.asImageBitmap(),contentDescription="Prévia",modifier=Modifier.fillMaxWidth().heightIn(max=280.dp))
   Button(enabled=!busy,onClick={execute{
    val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try{text=recognizer.process(InputImage.fromBitmap(bmp,0)).await().text;if(text.isBlank())"Nenhum texto reconhecido" else "Texto reconhecido"}finally{recognizer.close()}
   }},modifier=Modifier.fillMaxWidth()){Text("Extrair texto com IA")}
   if(!documents){
    OutlinedButton(enabled=!busy,onClick={execute{
     val labeler=ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
     try{labels=labeler.process(InputImage.fromBitmap(bmp,0)).await().sortedByDescending{it.confidence}.take(12).joinToString("\n"){it.text+" • "+(it.confidence*100).toInt()+"%"};if(labels.isBlank())"Nenhuma categoria encontrada" else "Categorias estimadas"}finally{labeler.close()}
    }},modifier=Modifier.fillMaxWidth()){Text("Reconhecer conteúdo da imagem")}
    if(labels.isNotBlank())Text(labels)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     OutlinedButton(enabled=!busy,onClick={execute{edited=withContext(Dispatchers.Default){Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,Matrix().apply{postRotate(90f)},true)};"Imagem rotacionada"}}){Text("Girar")}
     OutlinedButton(enabled=!busy,onClick={execute{edited=withContext(Dispatchers.Default){Bitmap.createBitmap(bmp.width,bmp.height,Bitmap.Config.ARGB_8888).also{out->Canvas(out).drawBitmap(bmp,0f,0f,Paint(Paint.ANTI_ALIAS_FLAG).apply{colorFilter=ColorMatrixColorFilter(ColorMatrix().apply{setSaturation(0f)})})}};"Filtro aplicado"}}){Text("P&B")}
     TextButton(enabled=!busy,onClick={edited=original}){Text("Restaurar")}
    }
    Button(enabled=!busy,onClick={execute{
     withContext(Dispatchers.IO){File(directory(),"imagem-"+System.currentTimeMillis()+".png").outputStream().use{check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}}
     refresh();"PNG salvo na biblioteca"
    }},modifier=Modifier.fillMaxWidth()){Text("Salvar PNG")}
   }
  }
  OutlinedTextField(value=text,onValueChange={text=it},label={Text("Texto editável")},modifier=Modifier.fillMaxWidth(),minLines=5,enabled=!busy)
  Button(enabled=!busy&&text.isNotBlank(),onClick={execute{
   val content=text;withContext(Dispatchers.IO){File(directory(),"texto-"+System.currentTimeMillis()+".txt").writeText(content)};refresh();"TXT salvo na biblioteca"
  }},modifier=Modifier.fillMaxWidth()){Text("Salvar TXT")}
  OutlinedButton(enabled=!busy&&text.isNotBlank(),onClick={execute{
   val content=text
   withContext(Dispatchers.IO){writeTextPdf(File(directory(),"documento-"+System.currentTimeMillis()+".pdf"),content)}
   refresh();"PDF salvo na biblioteca"
  }},modifier=Modifier.fillMaxWidth()){Text("Criar PDF")}
  if(busy){LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick={task?.cancel()}){Text("Cancelar")}}
  if(status.isNotBlank())Text(status,style=MaterialTheme.typography.bodySmall)
  if(!documents)Text("Geração de imagem por descrição e edição generativa ainda não estão integradas.",style=MaterialTheme.typography.bodySmall)
 }
}
private fun writeTextPdf(file:File,text:String){
 val paint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.BLACK;textSize=12f}
 val layout=android.text.StaticLayout.Builder.obtain(text,0,text.length,515,paint).setLineSpacing(2f,1f).build()
 val doc=PdfDocument()
 try{
  var line=0;var number=1
  while(line<layout.lineCount){
   val start=line;val top=layout.getLineTop(start)
   while(line<layout.lineCount&&layout.getLineBottom(line)-top<=752)line++
   if(line==start)line++
   val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,number++).create())
   page.canvas.save();page.canvas.clipRect(40,40,555,792);page.canvas.translate(40f,40f-top);layout.draw(page.canvas);page.canvas.restore();doc.finishPage(page)
  }
  file.outputStream().use{doc.writeTo(it)}
 }finally{doc.close()}
}
