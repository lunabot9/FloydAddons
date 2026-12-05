package gg.floyd.mixin

import com.google.gson.JsonParser
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.MethodInsnNode
import kotlin.test.assertTrue

/** Inspect bytecode without initializing Minecraft; run independently for every target. */
class MixinTargetCompatibilityTest {
    private fun read(name: String): ClassNode? = javaClass.getResourceAsStream("/$name.class")?.use {
        ClassNode().also { node -> ClassReader(it).accept(node, ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES) }
    }
    private fun AnnotationNode.fields(): Map<String, Any?> = values.orEmpty().chunked(2).associate { it[0] as String to it[1] }
    private fun annotations(visible: List<AnnotationNode>?, invisible: List<AnnotationNode>?) = visible.orEmpty() + invisible.orEmpty()

    @Test
    fun `vanilla injection selectors resolve on this Minecraft version`() {
        val config = javaClass.getResourceAsStream("/floydaddons.mixins.json")!!.bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
        val failures = mutableListOf<String>()
        for (entry in config.getAsJsonArray("client") + config.getAsJsonArray("mixins")) {
            val mixin = read("gg/floyd/mixin/" + entry.asString.replace('.', '/')) ?: continue
            val annotation = annotations(mixin.visibleAnnotations, mixin.invisibleAnnotations).firstOrNull { it.desc == "Lorg/spongepowered/asm/mixin/Mixin;" } ?: continue
            val targets = (annotation.fields()["value"] as? List<*>)?.filterIsInstance<Type>().orEmpty()
            for (target in targets.filter { it.internalName.startsWith("net/minecraft/") }) {
                val owner = read(target.internalName) ?: continue
                val hierarchy = generateSequence(owner) { it.superName?.let(::read) }.toList()
                val methods = hierarchy.flatMap { it.methods }
                val fields = hierarchy.flatMap { it.fields }
                for (field in mixin.fields) {
                    if (annotations(field.visibleAnnotations, field.invisibleAnnotations).any { it.desc == "Lorg/spongepowered/asm/mixin/Shadow;" } && fields.none { it.name == field.name && it.desc == field.desc }) {
                        failures += "${entry.asString}: shadow field ${field.name}:${field.desc} missing in ${target.className}"
                    }
                }
                for (method in mixin.methods) for (injector in annotations(method.visibleAnnotations, method.invisibleAnnotations)) {
                    if (injector.desc == "Lorg/spongepowered/asm/mixin/Shadow;" && methods.none { it.name == method.name && it.desc == method.desc }) {
                        failures += "${entry.asString}: shadow method ${method.name}${method.desc} missing in ${target.className}"
                    }
                    if (injector.desc == "Lorg/spongepowered/asm/mixin/gen/Accessor;") {
                        val name = injector.fields()["value"] as? String ?: continue
                        val args = Type.getArgumentTypes(method.desc)
                        val fieldType = if (args.isEmpty()) Type.getReturnType(method.desc) else args.single()
                        if (fields.none { it.name == name && it.desc == fieldType.descriptor }) failures += "${entry.asString}: accessor $name:${fieldType.descriptor} missing in ${target.className}"
                    }
                    if (injector.desc == "Lorg/spongepowered/asm/mixin/gen/Invoker;") {
                        val name = injector.fields()["value"] as? String ?: continue
                        if (methods.none { it.name == name && it.desc == method.desc }) failures += "${entry.asString}: invoker $name${method.desc} missing in ${target.className}"
                    }
                    if (!injector.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") && !injector.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) continue
                    val selectors = injector.fields()["method"] as? List<*> ?: continue
                    val matching = methods.filter { method -> selectors.filterIsInstance<String>().any { selector ->
                        val name = selector.substringBefore('(')
                        (name == "*" || method.name == name) && (!selector.contains('(') || method.desc == selector.substring(selector.indexOf('(')))
                    } }
                    if (matching.isEmpty()) {
                        failures += "${entry.asString}.${method.name}: $selectors missing in ${target.className}"
                        continue
                    }
                    if (injector.desc == "Lorg/spongepowered/asm/mixin/injection/Inject;") {
                        val args = Type.getArgumentTypes(method.desc).toList()
                        val callback = args.indexOfFirst { it.className.startsWith("org.spongepowered.asm.mixin.injection.callback.CallbackInfo") }
                        if (callback > 0 && matching.none { Type.getArgumentTypes(it.desc).toList() == args.take(callback) }) {
                            failures += "${entry.asString}.${method.name}: callback arguments ${args.take(callback)} do not match $selectors in ${target.className}"
                        }
                    }
                    if (injector.desc == "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;") {
                        val args = Type.getArgumentTypes(method.desc).toList()
                        val operation = args.indexOfFirst { it.className == "com.llamalad7.mixinextras.injector.wrapoperation.Operation" }
                        if (operation >= 0 && matching.none { Type.getArgumentTypes(it.desc).toList() == args.take(operation) }) {
                            failures += "${entry.asString}.${method.name}: wrapper arguments do not match $selectors in ${target.className}"
                        }
                    }
                    val atValue = injector.fields()["at"]
                    val points = (if (atValue is List<*>) atValue else listOf(atValue)).filterIsInstance<AnnotationNode>()
                    for (point in points) {
                        val fields = point.fields()
                        if (fields["value"] != "INVOKE") continue
                        val invocation = fields["target"] as? String ?: continue
                        if (!invocation.startsWith("Lnet/minecraft/") && !invocation.startsWith("Lorg/joml/") && !invocation.startsWith("Lcom/mojang/")) continue
                        val ownerName = invocation.substringAfter('L').substringBefore(';')
                        val signature = invocation.substringAfter(';')
                        val count = matching.sumOf { candidate -> candidate.instructions.count { instruction ->
                            instruction is MethodInsnNode && instruction.owner == ownerName && instruction.name + instruction.desc == signature
                        } }
                        val ordinal = fields["ordinal"] as? Int ?: -1
                        if (count <= ordinal.coerceAtLeast(0)) failures += "${entry.asString}.${method.name}: INVOKE $invocation ordinal=$ordinal absent in $selectors"
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
