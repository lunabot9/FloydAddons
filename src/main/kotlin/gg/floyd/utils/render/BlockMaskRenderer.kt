package gg.floyd.utils.render

import com.mojang.blaze3d.opengl.GlStateManager
import com.mojang.blaze3d.opengl.GlTexture
import gg.floyd.FloydAddonsMod.mc
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.lwjgl.opengl.GL33C.*

/** Union block shapes in a separate mask; only the mask's exterior gets an outline. */
object BlockMaskRenderer {
    private var maskProgram = 0
    private var edgeProgram = 0
    private var vao = 0
    private var vbo = 0
    private var framebuffer = 0
    private var compositeFramebuffer = 0
    private var texture = 0
    private var width = 0
    private var height = 0
    private var uploaded: List<AABB>? = null
    private var origin = Vec3.ZERO
    private var vertices = 0
    private var frames = 0L
    private var failure: String? = null

    fun state(): Map<String, Any?> = mapOf("frames" to frames, "shapeBoxes" to (uploaded?.size ?: 0), "failure" to failure)

    fun clearGeometry() {
        uploaded = null
        vertices = 0
    }

    fun draw(boxes: List<AABB>, argb: Int, style: Int) {
        if (boxes.isEmpty()) return
        val target = mc.mainRenderTarget
        if (target.colorTexture !is GlTexture) return
        // Direct GL follows the existing panel renderer, with all touched state restored.
        val drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)
        val readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING)
        val viewport = IntArray(4).also { glGetIntegerv(GL_VIEWPORT, it) }
        val oldProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING)
        val oldBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING)
        val activeTexture = glGetInteger(GL_ACTIVE_TEXTURE)
        glActiveTexture(GL_TEXTURE0)
        val oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D)
        val oldSampler = glGetInteger(GL_SAMPLER_BINDING)
        val caps = intArrayOf(GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST)
        val enabled = caps.map { glIsEnabled(it) }
        val depthMask = glGetBoolean(GL_DEPTH_WRITEMASK)
        val colorMask = org.lwjgl.BufferUtils.createByteBuffer(4).also { glGetBooleanv(GL_COLOR_WRITEMASK, it) }
        val clearColor = FloatArray(4).also { glGetFloatv(GL_COLOR_CLEAR_VALUE, it) }
        val blend = intArrayOf(glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB), glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA))
        try {
            if (maskProgram == 0) initialize()
            glBindVertexArray(vao)
            glBindBuffer(GL_ARRAY_BUFFER, vbo)
            if (uploaded !== boxes) upload(boxes)
            val matrix = WorldToScreen.maskMatrix(origin) ?: return
            if (width != target.width || height != target.height) {
                width = target.width; height = target.height
                glBindTexture(GL_TEXTURE_2D, texture)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, width, height, 0, GL_RED, GL_UNSIGNED_BYTE, 0L)
            }
            GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, framebuffer)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE)
            glViewport(0, 0, width, height)
            caps.forEach { glDisable(it) }
            glDepthMask(false)
            glColorMask(true, true, true, true)
            glClearColor(0f, 0f, 0f, 0f)
            glClear(GL_COLOR_BUFFER_BIT)
            glUseProgram(maskProgram)
            glUniformMatrix4fv(glGetUniformLocation(maskProgram, "MVP"), false, matrix.get(FloatArray(16)))
            glDrawArrays(GL_TRIANGLES, 0, vertices)

            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, compositeFramebuffer)
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, (target.colorTexture as GlTexture).glId(), 0)
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
            glUseProgram(edgeProgram)
            glBindTexture(GL_TEXTURE_2D, texture)
            glBindSampler(0, 0)
            glUniform1i(glGetUniformLocation(edgeProgram, "Mask"), 0)
            glUniform4f(glGetUniformLocation(edgeProgram, "Tint"), (argb ushr 16 and 255) / 255f, (argb ushr 8 and 255) / 255f, (argb and 255) / 255f, (argb ushr 24) / 255f)
            glUniform1i(glGetUniformLocation(edgeProgram, "Style"), style)
            glEnable(GL_BLEND)
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glDrawArrays(GL_TRIANGLES, 0, 3)
            frames++
        } catch (error: Exception) {
            if (failure == null) gg.floyd.FloydAddonsMod.logger.error("Block Search mask failed", error)
            failure = error.toString()
        } finally {
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo)
            GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo)
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
            glUseProgram(oldProgram)
            glBindVertexArray(oldVao)
            glBindBuffer(GL_ARRAY_BUFFER, oldBuffer)
            glBindSampler(0, oldSampler)
            glBindTexture(GL_TEXTURE_2D, oldTexture)
            glActiveTexture(activeTexture)
            caps.forEachIndexed { i, cap -> if (enabled[i]) glEnable(cap) else glDisable(cap) }
            glDepthMask(depthMask)
            glColorMask(colorMask[0].toInt() != 0, colorMask[1].toInt() != 0, colorMask[2].toInt() != 0, colorMask[3].toInt() != 0)
            glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3])
            glBlendFuncSeparate(blend[0], blend[1], blend[2], blend[3])
        }
    }

    private fun upload(boxes: List<AABB>) {
        origin = Vec3(boxes[0].minX, boxes[0].minY, boxes[0].minZ)
        val indices = intArrayOf(0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5)
        val data = FloatArray(boxes.size * 108)
        var n = 0
        for (box in boxes) for (i in indices) {
            data[n++] = ((if (i and 1 == 0) box.minX else box.maxX) - origin.x).toFloat()
            data[n++] = ((if (i and 2 == 0) box.minY else box.maxY) - origin.y).toFloat()
            data[n++] = ((if (i and 4 == 0) box.minZ else box.maxZ) - origin.z).toFloat()
        }
        glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW)
        vertices = n / 3
        uploaded = boxes
    }

    private fun initialize() {
        maskProgram = program("""
            #version 330 core
            layout(location=0) in vec3 Position;
            uniform mat4 MVP;
            void main() { gl_Position = MVP * vec4(Position, 1.0); }
        """.trimIndent(), """
            #version 330 core
            out vec4 FragColor;
            void main() { FragColor = vec4(1.0); }
        """.trimIndent())
        edgeProgram = program("""
            #version 330 core
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
        """.trimIndent(), """
            #version 330 core
            uniform sampler2D Mask;
            uniform vec4 Tint;
            uniform int Style;
            out vec4 FragColor;
            float maskAt(ivec2 p) {
                ivec2 size = textureSize(Mask, 0);
                if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, size))) return 0.0;
                return texelFetch(Mask, p, 0).r;
            }
            void main() {
                ivec2 p = ivec2(gl_FragCoord.xy);
                float center = maskAt(p), outer = center;
                for (int y=-2; y<=2; y++) for (int x=-2; x<=2; x++) {
                    float kernel = clamp(3.0-length(vec2(x,y)), 0.0, 1.0);
                    outer = max(outer, maskAt(p+ivec2(x,y)) * kernel);
                }
                float edge = outer * (1.0-center);
                float alpha = Style == 1 ? center * 0.22 : (Style == 2 ? max(edge, center * 0.15) : edge);
                FragColor = vec4(Tint.rgb, Tint.a * alpha);
            }
        """.trimIndent())
        vao = glGenVertexArrays(); vbo = glGenBuffers()
        glBindVertexArray(vao); glBindBuffer(GL_ARRAY_BUFFER, vbo)
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0L)
        framebuffer = glGenFramebuffers(); compositeFramebuffer = glGenFramebuffers(); texture = glGenTextures()
        glBindTexture(GL_TEXTURE_2D, texture)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
    }

    private fun program(vertex: String, fragment: String): Int {
        fun shader(type: Int, source: String): Int {
            val id = glCreateShader(type)
            glShaderSource(id, source); glCompileShader(id)
            check(glGetShaderi(id, GL_COMPILE_STATUS) != GL_FALSE) { glGetShaderInfoLog(id) }
            return id
        }
        val vs = shader(GL_VERTEX_SHADER, vertex); val fs = shader(GL_FRAGMENT_SHADER, fragment)
        val id = glCreateProgram()
        glAttachShader(id, vs); glAttachShader(id, fs); glLinkProgram(id)
        glDeleteShader(vs); glDeleteShader(fs)
        check(glGetProgrami(id, GL_LINK_STATUS) != GL_FALSE) { glGetProgramInfoLog(id) }
        return id
    }
}
