package gg.floyd.utils.platform

//? if >=26.3 {
/*import com.mojang.blaze3d.platform.InputConstants
import org.lwjgl.sdl.SDLVideo.*
import org.lwjgl.sdl.SDLMouse.*
import org.lwjgl.sdl.SDL_Rect
import org.lwjgl.system.MemoryStack
import java.nio.IntBuffer
import java.nio.LongBuffer

/** Source adapter for the pre-SDL targets; values always come from the current backend. */
object GLFW {
    const val GLFW_KEY_1 = InputConstants.KEY_1
    const val GLFW_KEY_2 = InputConstants.KEY_2
    const val GLFW_KEY_3 = InputConstants.KEY_3
    const val GLFW_KEY_4 = InputConstants.KEY_4
    const val GLFW_KEY_5 = InputConstants.KEY_5
    const val GLFW_KEY_6 = InputConstants.KEY_6
    const val GLFW_KEY_7 = InputConstants.KEY_7
    const val GLFW_KEY_8 = InputConstants.KEY_8
    const val GLFW_KEY_9 = InputConstants.KEY_9
    const val GLFW_KEY_A = InputConstants.KEY_A
    const val GLFW_KEY_BACKSPACE = InputConstants.KEY_BACKSPACE
    const val GLFW_KEY_C = InputConstants.KEY_C
    const val GLFW_KEY_DELETE = InputConstants.KEY_DELETE
    const val GLFW_KEY_DOWN = InputConstants.KEY_DOWN
    const val GLFW_KEY_END = InputConstants.KEY_END
    const val GLFW_KEY_ENTER = InputConstants.KEY_RETURN
    const val GLFW_KEY_EQUAL = InputConstants.KEY_EQUALS
    const val GLFW_KEY_ESCAPE = InputConstants.KEY_ESCAPE
    const val GLFW_KEY_F = InputConstants.KEY_F
    const val GLFW_KEY_HOME = InputConstants.KEY_HOME
    const val GLFW_KEY_KP_ENTER = InputConstants.KEY_NUMPADENTER
    const val GLFW_KEY_LEFT = InputConstants.KEY_LEFT
    const val GLFW_KEY_LEFT_ALT = InputConstants.KEY_LALT
    const val GLFW_KEY_MINUS = InputConstants.KEY_MINUS
    const val GLFW_KEY_N = InputConstants.KEY_N
    const val GLFW_KEY_P = InputConstants.KEY_P
    const val GLFW_KEY_RIGHT = InputConstants.KEY_RIGHT
    const val GLFW_KEY_RIGHT_ALT = InputConstants.KEY_RALT
    const val GLFW_KEY_RIGHT_SHIFT = InputConstants.KEY_RSHIFT
    const val GLFW_KEY_TAB = InputConstants.KEY_TAB
    @JvmField val GLFW_KEY_UNKNOWN = InputConstants.UNKNOWN.value
    const val GLFW_KEY_UP = InputConstants.KEY_UP
    const val GLFW_KEY_V = InputConstants.KEY_V
    const val GLFW_KEY_W = InputConstants.KEY_W
    const val GLFW_KEY_X = InputConstants.KEY_X
    const val GLFW_KEY_Y = InputConstants.KEY_Y
    const val GLFW_KEY_Z = InputConstants.KEY_Z
    const val GLFW_MOD_SHIFT = InputConstants.MOD_SHIFT
    const val GLFW_MOD_CONTROL = InputConstants.MOD_CONTROL
    const val GLFW_MOUSE_BUTTON_LAST = InputConstants.MOUSE_BUTTON_8
    const val GLFW_PRESS = 1
    const val GLFW_RELEASE = 0
    const val GLFW_TRUE = 1
    const val GLFW_FALSE = 0
    const val GLFW_DECORATED = 1
    const val GLFW_MAXIMIZED = 2
    const val GLFW_DONT_CARE = -1
    fun glfwGetKey(window: Long, key: Int) = if (InputConstants.isKeyDown(key)) GLFW_PRESS else GLFW_RELEASE
    fun glfwGetMouseButton(window: Long, button: Int) = if (SDL_GetMouseState(null, null) and (1 shl (button - 1)) != 0) GLFW_PRESS else GLFW_RELEASE
    fun glfwGetPrimaryMonitor() = SDL_GetPrimaryDisplay().toLong()
    fun glfwGetMonitors(): LongBuffer? {
        val ids = SDL_GetDisplays() ?: return null
        return try { LongBuffer.wrap(LongArray(ids.remaining()) { ids.get(it).toLong() }) }
        finally { org.lwjgl.sdl.SDLStdinc.SDL_free(ids) }
    }
    class VideoMode(private val w: Int, private val h: Int, private val hz: Int) {
        fun width() = w
        fun height() = h
        fun refreshRate() = hz
    }
    fun glfwGetVideoMode(display: Long): VideoMode? = SDL_GetDesktopDisplayMode(display.toInt())?.let { VideoMode(it.w(), it.h(), it.refresh_rate().toInt()) }
    fun glfwGetMonitorPos(display: Long, x: IntBuffer, y: IntBuffer) {
        MemoryStack.stackPush().use { stack -> val bounds = SDL_Rect.malloc(stack); check(SDL_GetDisplayBounds(display.toInt(), bounds)); x.put(0,bounds.x()); y.put(0,bounds.y()) }
    }
    fun glfwGetMonitorPos(display: Long, x: IntArray, y: IntArray) { MemoryStack.stackPush().use { st -> val a=st.mallocInt(1); val b=st.mallocInt(1); glfwGetMonitorPos(display,a,b); x[0]=a[0]; y[0]=b[0] } }
    fun glfwGetWindowPos(window: Long, x: IntArray, y: IntArray) { MemoryStack.stackPush().use { st -> val a=st.mallocInt(1); val b=st.mallocInt(1); glfwGetWindowPos(window,a,b); x[0]=a[0]; y[0]=b[0] } }
    fun glfwGetWindowSize(window: Long, x: IntArray, y: IntArray) { MemoryStack.stackPush().use { st -> val a=st.mallocInt(1); val b=st.mallocInt(1); glfwGetWindowSize(window,a,b); x[0]=a[0]; y[0]=b[0] } }
    fun glfwGetWindowPos(window: Long, x: IntBuffer, y: IntBuffer) { check(SDL_GetWindowPosition(window,x,y)) }
    fun glfwGetWindowSize(window: Long, w: IntBuffer, h: IntBuffer) { check(SDL_GetWindowSize(window,w,h)) }
    fun glfwGetWindowAttrib(window: Long, attribute: Int): Int {
        val flags = SDL_GetWindowFlags(window)
        return if (when(attribute) { GLFW_DECORATED -> flags and SDL_WINDOW_BORDERLESS == 0L; GLFW_MAXIMIZED -> flags and SDL_WINDOW_MAXIMIZED != 0L; else -> false }) GLFW_TRUE else GLFW_FALSE
    }
    fun glfwSetWindowAttrib(window: Long, attribute: Int, value: Int) { require(attribute == GLFW_DECORATED); check(SDL_SetWindowBordered(window,value == GLFW_TRUE)) }
    fun glfwMaximizeWindow(window: Long) { check(SDL_MaximizeWindow(window)) }
    fun glfwRestoreWindow(window: Long) { check(SDL_RestoreWindow(window)) }
    fun glfwSetWindowMonitor(window: Long, monitor: Long, x: Int, y: Int, w: Int, h: Int, hz: Int) {
        check(SDL_SetWindowFullscreen(window, monitor != 0L))
        if(monitor == 0L) { check(SDL_SetWindowPosition(window,x,y)); check(SDL_SetWindowSize(window,w,h)) }
    }
}
typealias GLFWVidMode = GLFW.VideoMode
*///?}
