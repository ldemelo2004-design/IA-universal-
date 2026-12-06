package studio.iauniversal
import org.junit.Test
import org.junit.Assert.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LocalGlbTest{
 private fun triangle():ByteArray{
  val json="""{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]}],"bufferViews":[{"buffer":0,"byteLength":36}],"buffers":[{"byteLength":36}]}""".toByteArray()
  val n=(json.size+3) and -4;val total=28+n+36
  val b=ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
  b.putInt(0x46546c67).putInt(2).putInt(total).putInt(n).putInt(0x4e4f534a).put(json)
  repeat(n-json.size){b.put(32.toByte())}
  b.putInt(36).putInt(0x004e4942)
  floatArrayOf(0f,0f,0f,1f,0f,0f,0f,1f,0f).forEach{b.putFloat(it)}
  return b.array()
 }
 @Test fun preservesMeshAndAddsRealClip(){
  val original=LocalGlb.parse(triangle());assertEquals(3,original.sampleVertices().size)
  for(kind in listOf("rotation","bounce","sway")){
   val output=LocalGlb.parse(original.animated("Test",kind,4f,.5f))
   assertEquals(1,output.meshCount);assertEquals(1,output.animationCount)
   assertArrayEquals(original.bin,output.bin.copyOfRange(0,original.bin.size))
   assertEquals(1,output.json.getJSONArray("scenes").getJSONObject(0).getJSONArray("nodes").getInt(0))
   assertEquals(3,output.sampleVertices().size)
   val clip=output.json.getJSONArray("animations").getJSONObject(0)
   assertEquals(if(kind=="bounce")"translation" else "rotation",clip.getJSONArray("channels").getJSONObject(0).getJSONObject("target").getString("path"))
  }
 }
 @Test(expected=IllegalArgumentException::class) fun rejectsInvalidHeader(){LocalGlb.parse(ByteArray(32))}
 @Test(expected=IllegalArgumentException::class) fun rejectsTruncatedBuffer(){LocalGlb.parse(triangle().copyOf(triangle().size-4))}
}
