package gg.floyd.features.impl.misc

import com.google.gson.Gson
import com.google.gson.JsonArray
import gg.floyd.clickgui.settings.impl.ListSetting
import kotlin.test.Test
import kotlin.test.assertEquals

class FloydCalculatorEngineTest {
    private fun enter(calculator: FloydCalculatorEngine, digits: String) = digits.forEach { calculator.digit(it.digitToInt()) }

    @Test fun `commas appear while typing and backspace crosses grouping boundaries`() {
        val calculator = FloydCalculatorEngine()
        enter(calculator, "1234567")
        assertEquals("1,234,567", calculator.display)
        repeat(4) { calculator.backspace() }
        assertEquals("123", calculator.display)
        calculator.digit(4)
        assertEquals("1,234", calculator.display)
        calculator.decimal()
        assertEquals("1,234.", calculator.display)
        enter(calculator, "0050")
        assertEquals("1,234.0050", calculator.display)
    }

    @Test fun `grouped operands calculate and repeated equals retains commas`() {
        val calculator = FloydCalculatorEngine()
        enter(calculator, "999999")
        calculator.binary(CalculatorBinaryOperation.ADD)
        assertEquals("999,999 +", calculator.expression)
        calculator.digit(1)
        calculator.equals()
        assertEquals("1,000,000", calculator.display)
        assertEquals(CalculatorHistoryEntry("999,999 + 1 =", "1,000,000"), calculator.history.first())
        calculator.equals()
        assertEquals("1,000,001", calculator.display)
        calculator.binary(CalculatorBinaryOperation.SUBTRACT)
        enter(calculator, "2000000")
        calculator.equals()
        assertEquals("-999,999", calculator.display)
    }

    @Test fun `old history is grouped and recalled results remain usable in arithmetic`() {
        val calculator = FloydCalculatorEngine(mutableListOf(CalculatorHistoryEntry("1000000 + 2500.5 =", "1002500.5")))
        assertEquals(CalculatorHistoryEntry("1,000,000 + 2,500.5 =", "1,002,500.5"), calculator.history.first())
        calculator.recallHistory(calculator.history.first())
        calculator.binary(CalculatorBinaryOperation.MULTIPLY)
        calculator.digit(2)
        calculator.equals()
        assertEquals("2,005,001", calculator.display)
    }

    @Test fun `grouping preserves negative fractions error text and scientific notation`() {
        assertEquals("-1,234,567.00100", CalculatorNumberFormat.number("-1234567.00100"))
        assertEquals("0.000123456", CalculatorNumberFormat.number("0.000123456"))
        assertEquals("1.2345678901E100", CalculatorNumberFormat.number("1.2345678901E100"))
        assertEquals("Cannot divide by zero", CalculatorNumberFormat.number("Cannot divide by zero"))
        assertEquals("sqr(1,234,567)", CalculatorNumberFormat.expression("sqr(1234567)"))
    }
    @Test
    fun `standard mode evaluates operations immediately`() {
        val calculator = FloydCalculatorEngine()
        calculator.digit(2)
        calculator.binary(CalculatorBinaryOperation.ADD)
        calculator.digit(3)
        calculator.binary(CalculatorBinaryOperation.MULTIPLY)
        calculator.digit(4)
        calculator.equals()

        assertEquals("20", calculator.display)
        assertEquals("5 × 4 =", calculator.expression)
    }

    @Test
    fun `equals repeats the last operation`() {
        val calculator = FloydCalculatorEngine()
        calculator.digit(7)
        calculator.binary(CalculatorBinaryOperation.ADD)
        calculator.digit(2)
        calculator.equals()
        calculator.equals()

        assertEquals("11", calculator.display)
        assertEquals("9 + 2 =", calculator.expression)
    }

    @Test
    fun `divide by zero reports error and next digit starts fresh`() {
        val calculator = FloydCalculatorEngine()
        calculator.digit(9)
        calculator.binary(CalculatorBinaryOperation.DIVIDE)
        calculator.digit(0)
        calculator.equals()
        assertEquals("Cannot divide by zero", calculator.display)

        calculator.digit(4)
        assertEquals("4", calculator.display)
    }

    @Test
    fun `percent follows windows addition semantics`() {
        val calculator = FloydCalculatorEngine()
        calculator.digit(2)
        calculator.digit(0)
        calculator.digit(0)
        calculator.binary(CalculatorBinaryOperation.ADD)
        calculator.digit(1)
        calculator.digit(0)
        calculator.percent()
        calculator.equals()

        assertEquals("220", calculator.display)
    }

    @Test
    fun `history stores newest calculations and can recall or clear results`() {
        val calculator = FloydCalculatorEngine()
        calculator.digit(2)
        calculator.binary(CalculatorBinaryOperation.ADD)
        calculator.digit(3)
        calculator.equals()
        calculator.clearAll()
        calculator.digit(9)
        calculator.binary(CalculatorBinaryOperation.DIVIDE)
        calculator.digit(3)
        calculator.equals()

        assertEquals(2, calculator.history.size)
        assertEquals("9 ÷ 3 =", calculator.history[0].expression)
        assertEquals("3", calculator.history[0].result)
        assertEquals("2 + 3 =", calculator.history[1].expression)
        assertEquals("5", calculator.history[1].result)

        calculator.recallHistory(calculator.history[1])
        assertEquals("5", calculator.display)
        calculator.clearHistory()
        assertEquals(emptyList(), calculator.history)
    }

    @Test
    fun `recording and clearing history persist to the next engine`() {
        val gson = Gson()
        var saved = JsonArray()
        fun newEngine(): FloydCalculatorEngine {
            val setting = ListSetting("History", mutableListOf<CalculatorHistoryEntry>())
            setting.read(saved, gson)
            return FloydCalculatorEngine(setting.value) { saved = setting.write(gson).asJsonArray }
        }

        val first = newEngine()
        first.digit(2)
        first.binary(CalculatorBinaryOperation.ADD)
        first.digit(3)
        first.equals()
        first.equals()

        val restored = newEngine()
        assertEquals(
            listOf(CalculatorHistoryEntry("5 + 3 =", "8"), CalculatorHistoryEntry("2 + 3 =", "5")),
            restored.history,
        )
        assertEquals("0", restored.display)
        restored.clearHistory()
        assertEquals(emptyList(), newEngine().history)
    }
}
