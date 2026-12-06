package studio.iauniversal

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** A self-contained binary glTF 2.0 file. Animation adds a parent node, preserving existing meshes, skins and clips. */
class LocalGlb private constructor(val json: JSONObject, val bin: ByteArray) {
 companion object {
  private const val MAGIC=0x46546c67
  private const val JSON_CHUNK=0x4e4f534a
  private const val BIN_CHUNK=0x004e4942
  const val MAX_BYTES=96*1024*1024
  fun parse(bytes:ByteArray):LocalGlb {
   require(bytes.size in 20..MAX_BYTES){"GLB vazio ou maior que 96 MiB."}
   val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
   require(b.int==MAGIC && b.int==2 && b.int==bytes.size){"GLB 2.0 inválido."}
   val len=b.int
   require(len>=4 && len%4==0 && b.int==JSON_CHUNK && len<=b.remaining()){"JSON GLB inválido."}
   val text=ByteArray(len);b.get(text)
   val j=JSONObject(String(text,Charsets.UTF_8).trimEnd(' ','\u0000','\n','\r','\t'))
   require(j.getJSONObject("asset").getString("version")=="2.0"){"Versão glTF não suportada"}
   require(j.optJSONArray("meshes")?.length() ?: 0 > 0){"O GLB não contém malhas."}
   var data=ByteArray(0)
   if(b.remaining()>0){
    require(b.remaining()>=8)
    val n=b.int;require(n>=0 && n%4==0 && b.int==BIN_CHUNK && n==b.remaining()){"BIN GLB inválido."}
    data=ByteArray(n);b.get(data)
   }
   val buffers=j.optJSONArray("buffers") ?: JSONArray()
   require(buffers.length()<=1 && (buffers.length()==0 || !buffers.getJSONObject(0).has("uri"))){"Buffers externos não são aceitos."}
   if(buffers.length()>0)require(buffers.getJSONObject(0).getLong("byteLength") in 0..data.size.toLong()){"Buffer truncado."}
   val images=j.optJSONArray("images")?:JSONArray()
   for(i in 0 until images.length())require(!images.getJSONObject(i).has("uri")){"Textura externa não incluída no GLB."}
   return LocalGlb(j,data)
  }
 }
 private fun array(j:JSONObject,key:String):JSONArray = j.optJSONArray(key) ?: JSONArray().also{j.put(key,it)}
 val meshCount get()=json.optJSONArray("meshes")?.length()?:0
 val animationCount get()=json.optJSONArray("animations")?.length()?:0
 val materialCount get()=json.optJSONArray("materials")?.length()?:0
 val skinCount get()=json.optJSONArray("skins")?.length()?:0
 fun animated(name:String,kind:String,seconds:Float,amplitude:Float):ByteArray{
  require(kind in listOf("rotation","bounce","sway"))
  require(seconds.isFinite() && seconds in 0.5f..30f && amplitude.isFinite() && amplitude in 0.01f..10f)
  val j=JSONObject(json.toString());val nodes=array(j,"nodes");val scenes=j.getJSONArray("scenes")
  val scene=scenes.getJSONObject(j.optInt("scene",0));val old=scene.getJSONArray("nodes")
  require(old.length()>0){"Cena vazia."}
  val parent=nodes.length();nodes.put(JSONObject().put("name","Universal motion").put("children",JSONArray(old.toString())))
  scene.put("nodes",JSONArray().put(parent))
  val views=array(j,"bufferViews");val accessors=array(j,"accessors")
  val buffers=array(j,"buffers");if(buffers.length()==0)buffers.put(JSONObject().put("byteLength",0))
  val out=java.io.ByteArrayOutputStream();out.write(bin)
  fun floats(values:FloatArray,type:String,count:Int,bounds:Boolean=false):Int{
   while(out.size()%4!=0)out.write(0)
   val bytes=ByteBuffer.allocate(values.size*4).order(ByteOrder.LITTLE_ENDIAN)
   values.forEach{bytes.putFloat(it)}
   val index=views.length();views.put(JSONObject().put("buffer",0).put("byteOffset",out.size()).put("byteLength",bytes.capacity()))
   out.write(bytes.array())
   val acc=JSONObject().put("bufferView",index).put("componentType",5126).put("count",count).put("type",type)
   if(bounds)acc.put("min",JSONArray().put(0)).put("max",JSONArray().put(seconds.toDouble()))
   val a=accessors.length();accessors.put(acc);return a
  }
  val times=FloatArray(5){seconds*it/4}
  val input=floats(times,"SCALAR",5,true)
  val rotation=kind=="rotation" || kind=="sway"
  val output=if(rotation){
   val values=FloatArray(20)
   for(i in 0..4){
    val angle=if(kind=="rotation") 2*PI*i/4 else sin(PI*i/2)*amplitude.coerceAtMost(3.14f)
    values[i*4+1]=sin(angle/2).toFloat();values[i*4+3]=cos(angle/2).toFloat()
   }
   floats(values,"VEC4",5)
  }else{
   val values=FloatArray(15)
   for(i in 0..4)values[i*3+1]=abs(sin(PI*i/2)).toFloat()*amplitude
   floats(values,"VEC3",5)
  }
  array(j,"animations").put(JSONObject().put("name",name.take(80)).put("samplers",JSONArray().put(JSONObject().put("input",input).put("output",output).put("interpolation","LINEAR"))).put("channels",JSONArray().put(JSONObject().put("sampler",0).put("target",JSONObject().put("node",parent).put("path",if(rotation)"rotation" else "translation")))))
  val binary=out.toByteArray();buffers.getJSONObject(0).put("byteLength",binary.size)
  val raw=j.toString().toByteArray(Charsets.UTF_8);val jsonSize=(raw.size+3) and -4;val binSize=(binary.size+3) and -4
  val total=28L+jsonSize+binSize;require(total<=MAX_BYTES){"Exportação excede limite local"}
  val result=ByteBuffer.allocate(total.toInt()).order(ByteOrder.LITTLE_ENDIAN)
  result.putInt(MAGIC).putInt(2).putInt(total.toInt()).putInt(jsonSize).putInt(JSON_CHUNK).put(raw)
  repeat(jsonSize-raw.size){result.put(32.toByte())}
  result.putInt(binSize).putInt(BIN_CHUNK).put(binary);repeat(binSize-binary.size){result.put(0.toByte())}
  return result.array().also{parse(it)}
 }
 /** Static local-space sample for an honest mesh inspector, not a full scene renderer. */
 fun sampleVertices(limit:Int=7000):List<FloatArray>{
  val result=ArrayList<FloatArray>();val meshes=json.getJSONArray("meshes")
  val acc=json.optJSONArray("accessors")?:return result;val views=json.optJSONArray("bufferViews")?:return result
  val buf=ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
  for(m in 0 until meshes.length()){
   val p=meshes.getJSONObject(m).getJSONArray("primitives")
   for(k in 0 until p.length()){
    val index=p.getJSONObject(k).getJSONObject("attributes").optInt("POSITION",-1)
    if(index<0)continue
    val a=acc.getJSONObject(index)
    if(a.optString("type")!="VEC3" || a.optInt("componentType")!=5126 || a.has("sparse") || !a.has("bufferView"))continue
    val v=views.getJSONObject(a.getInt("bufferView"))
    val offset=v.optInt("byteOffset").toLong()+a.optInt("byteOffset");val stride=v.optInt("byteStride",12);val count=a.getInt("count")
    require(offset>=0 && stride>=12 && count>=0 && (count==0 || offset+(count-1L)*stride+12<=bin.size)){"Accessor fora do buffer"}
    val step=maxOf(1,count/maxOf(1,limit-result.size))
    for(i in 0 until count step step){
     if(result.size>=limit)return result
     val o=(offset+i.toLong()*stride).toInt()
     val point=floatArrayOf(buf.getFloat(o),buf.getFloat(o+4),buf.getFloat(o+8))
     if(point.all{it.isFinite()})result.add(point)
    }
   }
  }
  return result
 }
}
