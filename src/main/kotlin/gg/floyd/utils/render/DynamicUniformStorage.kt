package gg.floyd.utils.render

//? if >=26.3 {
/*import com.mojang.renderpearl.api.buffers.GpuBuffer
import net.minecraft.client.renderer.DynamicGpuDataStorage
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped
import java.nio.ByteBuffer

/** Uses vanilla's mapped GPU-data allocator, retaining its frame lifetime and alignment. */
internal class DynamicUniformStorage<T : DynamicUniformStorage.DynamicUniform>(name: String, size: Int, count: Int) {
    interface DynamicUniform
    private val storage = DynamicGpuDataStorageMapped<DynamicGpuDataStorage.DynamicGpuData>(
        name, size, GpuBuffer.USAGE_UNIFORM, count)
    fun writeUniform(writer: (ByteBuffer) -> Unit) = storage.writeData { buffer -> writer(buffer) }
    fun endFrame() = storage.endFrame()
}
*///?}
