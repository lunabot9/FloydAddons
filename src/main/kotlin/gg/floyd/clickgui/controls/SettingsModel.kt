package gg.floyd.clickgui.controls

import java.util.function.Consumer

/** A view onto Floyd's existing settings, with no external config registry or storage. */
open class Node(val id: String, val title: String?, val description: String?) {
    private val metadata = mutableMapOf<String, Any>()
    fun addMetadata(key: String, value: Any) { metadata[key] = value }
    @Suppress("UNCHECKED_CAST")
    fun <T> getMetadata(key: String): T? = metadata[key] as? T
}

class Tree(id: String, title: String?, description: String?, entries: Map<String, Node>?) : Node(id, title, description) {
    val map = LinkedHashMap(entries ?: emptyMap())
    fun put(property: Property<*>) { map[property.id] = property }
}

class Property<T : Any>(id: String, title: String?, description: String?,
    private val getter: () -> T, private val setter: (T) -> Unit) : Node(id, title, description) {
    enum class Display { SHOWN, HIDDEN }
    private val conditions = mutableListOf<() -> Display>()
    private val listeners = mutableSetOf<Consumer<Display>>()
    var display = Display.SHOWN
        private set
    fun get(): T = getter()
    fun set(value: T) { setter(value) }
    fun addDisplayCondition(condition: () -> Display) { conditions += condition; revaluateDisplay() }
    fun addDisplayListener(listener: Consumer<Display>) { listeners += listener }
    fun removeDisplayListener(listener: Consumer<Display>) { listeners -= listener }
    fun revaluateDisplay() {
        val next = if (conditions.all { it() == Display.SHOWN }) Display.SHOWN else Display.HIDDEN
        if (next != display) { display = next; listeners.toList().forEach { it.accept(next) } }
    }
}

object Properties {
    fun <T : Any> functional(getter: () -> T, setter: (T) -> Unit, id: String, title: String, description: String) =
        Property(id, title, description, getter, setter)
    fun <T : Any> simple(id: String, title: String, description: String, initial: T): Property<T> {
        var value = initial
        return Property(id, title, description, { value }, { value = it })
    }
}

fun interface ValueFormatter { fun format(value: Number): String }
data class FloydKeybind(val keyCodes: IntArray? = null, val mouseBtns: IntArray? = null)

sealed interface SettingNode {
    data class Leaf(val prop: Property<*>) : SettingNode
    data class Accordion(val tree: Tree) : SettingNode
}
sealed interface ConfigListEntry {
    data class Item(val node: SettingNode) : ConfigListEntry
}
fun buildCategories(tree: Tree): List<Property<*>> = tree.map.values.filterIsInstance<Property<*>>()
fun filterHiddenNodes(property: Property<*>): Property<*>? = property.takeIf { it.display == Property.Display.SHOWN }
fun flattenEntries(property: Property<*>): List<ConfigListEntry> = listOf(ConfigListEntry.Item(SettingNode.Leaf(property)))
fun flattenSearchEntries(properties: List<Property<*>>): List<ConfigListEntry> = properties.flatMap(::flattenEntries)
