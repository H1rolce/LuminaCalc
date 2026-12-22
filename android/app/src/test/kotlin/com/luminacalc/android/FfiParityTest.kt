package com.luminacalc.android

import com.luminacalc.android.feature.notebook.transformScientificNotation
import com.luminacalc.android.ui.i18n.SCIENTIFIC_CONSTANTS
import com.luminacalc.android.ui.i18n.SI_UNIT_CATEGORIES
import com.luminacalc.android.ui.i18n.StringsEn
import com.luminacalc.android.ui.i18n.StringsRu
import com.luminacalc.ffi.FfiAfterCommit
import com.luminacalc.ffi.FfiAngleUnit
import com.luminacalc.ffi.FfiBitOp
import com.luminacalc.ffi.FfiBitWidth
import com.luminacalc.ffi.FfiLang
import com.luminacalc.ffi.FfiLineOutput
import com.luminacalc.ffi.FfiMathNodeKind
import com.luminacalc.ffi.FfiPlotCurveInput
import com.luminacalc.ffi.FfiPlotParam
import com.luminacalc.ffi.FfiRadix
import com.luminacalc.ffi.FfiSciEval
import com.luminacalc.ffi.FfiSnapKind
import com.luminacalc.ffi.NotebookSession
import com.luminacalc.ffi.ProgrammerSession
import com.luminacalc.ffi.ScientificSession
import com.luminacalc.ffi.convertUnits
import com.luminacalc.ffi.evalQuick
import com.luminacalc.ffi.highlightExpression
import com.luminacalc.ffi.inspectPlotExpr
import com.luminacalc.ffi.samplePlotViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FfiParityTest {

    @Test
    fun exact96BitDecimalAndTrigParity() {
        val sum = evalQuick("0.1 + 0.2", FfiAngleUnit.DEG, 10u, FfiLang.EN)
        assertEquals("0.3", sum.plain)
        assertNull(sum.error)

        val trig = evalQuick("sin(30) + cos(60)", FfiAngleUnit.DEG, 10u, FfiLang.RU)
        assertEquals("1", trig.plain)
        assertNull(trig.error)

        val divZero = evalQuick("1 / 0", FfiAngleUnit.DEG, 8u, FfiLang.RU)
        assertNull(divZero.plain)
        assertEquals("Деление на ноль", divZero.error?.message)
    }

    @Test
    fun utf16HighlightSpansStayWithinKotlinStringBoundsOnCyrillic() {
        val expr = "скорость = 120 км/ч в м/с + sin(30°) + π + 2²"
        val spans = highlightExpression(expr, false)
        assertTrue(spans.isNotEmpty())
        for (sp in spans) {
            val start = sp.startUtf16.toInt()
            val end = sp.endUtf16.toInt()
            assertTrue("start=$start end=$end len=${expr.length}", start in 0..end && end <= expr.length)
        }
    }

    @Test
    fun defaultNotebookDocumentsEvaluateWithoutErrorsInBothLocales() {
        NotebookSession().use { nb ->
            for ((lang, doc) in listOf(FfiLang.EN to StringsEn.nbDefaultDoc, FfiLang.RU to StringsRu.nbDefaultDoc)) {
                val snap = nb.evaluate(doc, 8u, lang)
                assertTrue(snap.lines.size >= 20)
                for (line in snap.lines) {
                    assertFalse(
                        "lang=$lang line ${line.lineNumber} ('${line.source}') failed: ${line.output}",
                        line.output is FfiLineOutput.Error,
                    )
                }
            }
        }
    }

    @Test
    fun scientificSessionStackedFractionsAndSdToggle() {
        ScientificSession().use { sci ->
            sci.insertToken("2", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.insertFraction(false, 8u, FfiLang.EN)
            sci.insertToken("3", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.moveRight(8u, FfiLang.EN)
            sci.insertToken(" + ", FfiAfterCommit.CHAIN_ANS, 8u, FfiLang.EN)
            sci.insertToken("1", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.insertFraction(false, 8u, FfiLang.EN)
            sci.insertToken("6", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)

            val commit = sci.evaluateCommit(8u, FfiLang.EN)
            assertFalse(commit.isError)
            assertTrue(commit.snapshot.mathAst.nodes.any { it.kind == FfiMathNodeKind.FRAC })

            val evalVal = commit.snapshot.eval as FfiSciEval.Value
            assertEquals("5/6", evalVal.mainText)
            assertEquals(5L, evalVal.fraction?.num)
            assertEquals(6L, evalVal.fraction?.den)

            val decSnap = sci.toggleSd(false, 8u, FfiLang.EN)
            val decVal = decSnap.eval as FfiSciEval.Value
            assertEquals("0.83333333", decVal.mainText)
            assertNull(decVal.fraction)
        }
    }

    @Test
    fun mixedFractionsEvaluateCorrectlyInCoreAndScientificSession() {
        assertEquals("2.6", evalQuick("2 3/5", FfiAngleUnit.DEG, 8u, FfiLang.EN).plain)
        assertEquals("-2.6", evalQuick("-2 3/5", FfiAngleUnit.DEG, 8u, FfiLang.EN).plain)
        assertEquals("5.2", evalQuick("2 3/5 * 2", FfiAngleUnit.DEG, 8u, FfiLang.EN).plain)

        ScientificSession().use { sci ->
            // 2 3/5 == 2.6
            sci.insertToken("2", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.insertFraction(true, 8u, FfiLang.EN)
            sci.insertToken("3", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.jumpDown(8u, FfiLang.EN)
            val pos = sci.insertToken("5", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            assertEquals("((2) + (3)/(5))", pos.expr)
            assertTrue(pos.mathAst.nodes.any { it.kind == FfiMathNodeKind.MIXED_FRAC })
            assertEquals("2.6", (pos.eval as FfiSciEval.Value).plainText)

            // 2 3/5 * 2 == 5.2
            sci.jumpDown(8u, FfiLang.EN)
            val mul = sci.insertToken(" * 2", FfiAfterCommit.CHAIN_ANS, 8u, FfiLang.EN)
            assertEquals("((2) + (3)/(5)) * 2", mul.expr)
            assertEquals("5.2", (mul.eval as FfiSciEval.Value).plainText)

            // -2 3/5 == -2.6
            sci.clearAll(8u, FfiLang.EN)
            sci.insertToken("-", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.insertToken("2", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.insertFraction(true, 8u, FfiLang.EN)
            sci.insertToken("3", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            sci.jumpDown(8u, FfiLang.EN)
            val neg = sci.insertToken("5", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            assertEquals("-((2) + (3)/(5))", neg.expr)
            assertEquals("-2.6", (neg.eval as FfiSciEval.Value).plainText)
        }
    }

    @Test
    fun plotterSamplingAndSnapPointDetection() {
        val inspected = inspectPlotExpr("y = a * sin(b * x) + c", FfiLang.EN)
        assertTrue(inspected.valid)
        assertEquals(listOf("a", "b", "c"), inspected.params)

        val vp = samplePlotViewport(
            curves = listOf(
                FfiPlotCurveInput(1u, "y = x^2 - 4", true, 0u),
                FfiPlotCurveInput(2u, "y = x - 2", true, 1u),
            ),
            params = listOf(FfiPlotParam("a", 1.0)),
            xMin = -5.0,
            xMax = 5.0,
            yMin = -6.0,
            yMax = 10.0,
            samples = 400u,
            snapSteps = 300u,
            computeSnaps = true,
        )
        assertEquals(2, vp.curves.size)
        assertTrue(vp.snaps.any { it.kind == FfiSnapKind.ROOT && abs(it.x - 2.0) < 1e-3 })
        assertTrue(vp.snaps.any { it.kind == FfiSnapKind.EXTREMUM && abs(it.y + 4.0) < 1e-2 })
        assertTrue(vp.snaps.any { it.kind == FfiSnapKind.INTERSECTION })
    }

    @Test
    fun programmerBitRegisterAndSiUnitsStayInternational() {
        ProgrammerSession(0uL, FfiBitWidth.BITS64, false).use { prog ->
            val first = prog.setBit(7u, true)
            assertTrue(first.changed)
            assertEquals(0x80uL, first.snapshot.rawBits)

            val repeat = prog.setBit(7u, true)
            assertFalse("Setting an already-1 bit must report changed=false", repeat.changed)

            val xor = prog.applyExpression("0xFF ^ 0x0F", FfiLang.EN)
            assertNull(xor.error)
            assertEquals(0xF0uL, xor.snapshot.rawBits)

            val shifted = prog.applyUnary(FfiBitOp.SHL1)
            assertEquals(0x1E0uL, shifted.rawBits)

            val parsed = prog.setRadixText("DEAD BEEF", FfiRadix.HEX)
            assertTrue(parsed.accepted)
            assertEquals(0xDEAD_BEEFuL, parsed.snapshot.rawBits)
        }

        // Verify all SI unit categories convert cleanly through lumina-core
        for (cat in SI_UNIT_CATEGORIES) {
            val from = cat.units[cat.defaultFrom]
            val to = cat.units[cat.defaultTo]
            val res = convertUnits(cat.defaultValue, from, to, 6u, FfiLang.RU)
            assertNull("Conversion $from -> $to failed: ${res.error}", res.error)
            assertNotNull(res.shown)
        }
    }

    @Test
    fun allScientificConstantsPrecedenceEulerAndCursorEditingWork() {
        ScientificSession().use { sci ->
            // 1. Every CONST entry evaluates cleanly and exponent constants produce SCI_NUM AST nodes
            for (c in SCIENTIFIC_CONSTANTS) {
                sci.clearAll(8u, FfiLang.RU)
                val snap = sci.insertToken(c.token, FfiAfterCommit.REPLACE, 8u, FfiLang.RU)
                assertEquals(c.token, snap.expr)
                val ev = snap.eval as? FfiSciEval.Value
                assertNotNull("CONST '${c.symbol}' (${c.token}) failed: ${snap.eval}", ev)
                assertTrue(ev!!.mainText.isNotEmpty())
                if (c.token.contains('e') && c.token != "e") {
                    val sciNode = snap.mathAst.nodes.firstOrNull { it.kind == FfiMathNodeKind.SCI_NUM }
                    assertNotNull("Expected SCI_NUM node for ${c.token}", sciNode)
                    assertEquals(2, sciNode!!.children.size)
                }
            }

            // 2. Precedence & compound formulas with k, h, c
            for (expr in listOf(
                "1 / 1.380649e-23",
                "1.380649e-23^2",
                "-1.380649e-23",
                "1.380649e-23 * 300",
                "6.62607015e-34 * 299792458 / 500e-9",
            )) {
                sci.clearAll(8u, FfiLang.EN)
                val snap = sci.insertToken(expr, FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
                assertTrue("Expected Value for '$expr', got ${snap.eval}", snap.eval is FfiSciEval.Value)
            }

            // 3. Euler's e must not regress and must not be turned into SCI_NUM
            for (expr in listOf("e", "e - 1", "e + 2", "e^2", "2e", "2e - 1")) {
                sci.clearAll(8u, FfiLang.EN)
                val snap = sci.insertToken(expr, FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
                assertTrue("Expected Value for Euler '$expr', got ${snap.eval}", snap.eval is FfiSciEval.Value)
                assertFalse(
                    "Euler '$expr' must not produce SCI_NUM",
                    snap.mathAst.nodes.any { it.kind == FfiMathNodeKind.SCI_NUM },
                )
            }

            // 4. Cursor walk across entire 1.380649e-23 + deleting last digit, '-', 'e', AC
            sci.clearAll(8u, FfiLang.EN)
            sci.insertToken("1.380649e-23", FfiAfterCommit.REPLACE, 8u, FfiLang.EN)
            for (pos in 0u..12u) {
                assertEquals(pos, sci.setCursorByte(pos, 8u, FfiLang.EN).cursorByte)
            }
            val delDigit = sci.backspace(8u, FfiLang.EN)
            assertEquals("1.380649e-2", delDigit.expr)
            assertTrue(delDigit.eval is FfiSciEval.Value)

            sci.setCursorByte(10u, 8u, FfiLang.EN)
            val delMinus = sci.backspace(8u, FfiLang.EN)
            assertEquals("1.380649e2", delMinus.expr)
            assertTrue(delMinus.eval is FfiSciEval.Value)

            sci.setCursorByte(9u, 8u, FfiLang.EN)
            val delE = sci.backspace(8u, FfiLang.EN)
            assertEquals("1.3806492", delE.expr)
            assertTrue(delE.eval is FfiSciEval.Value)

            val ac = sci.clearAll(8u, FfiLang.EN)
            assertEquals("", ac.expr)
            assertEquals(0u, ac.cursorByte)
        }
    }

    @Test
    fun scientificNotationVisualTransformationOffsetMappingInvariantsHold() {
        val samples = listOf(
            "" to "",
            "1.380649e-23" to "1.380649×10⁻²³",
            "6.02214076e23" to "6.02214076×10²³",
            "1.5E+10" to "1.5×10⁺¹⁰",
            "h = 6.62607015e-34\nc = 299792458\nh * c / 500e-9" to
                "h = 6.62607015×10⁻³⁴\nc = 299792458\nh * c / 500×10⁻⁹",
            "e - 1 + 2e + e^2" to "e - 1 + 2e + e^2",
            "0x1e-2 + x1e-3" to "0x1e-2 + x1e-3",
            "# комментарий 1.38e-23\n#1 + 1.380649e-23\n// 6.02e23" to
                "# комментарий 1.38e-23\n#1 + 1.380649×10⁻²³\n// 6.02e23",
            "1.380649e-" to "1.380649e-",
            "1.380649e" to "1.380649e",
        )

        for ((raw, expected) in samples) {
            val res = transformScientificNotation(raw)
            assertEquals("raw='$raw'", expected, res.transformed)

            val m = res.offsetMapping
            assertEquals(0, m.originalToTransformed(0))
            assertEquals(res.transformed.length, m.originalToTransformed(raw.length))
            assertEquals(0, m.transformedToOriginal(0))
            assertEquals(raw.length, m.transformedToOriginal(res.transformed.length))

            var prevT = 0
            for (o in 0..raw.length) {
                val t = m.originalToTransformed(o)
                assertTrue("orig=$o -> trans=$t out of bounds for '$raw'", t in prevT..res.transformed.length)
                prevT = t
            }
            var prevO = 0
            for (t in 0..res.transformed.length) {
                val o = m.transformedToOriginal(t)
                assertTrue("trans=$t -> orig=$o out of bounds for '$raw'", o in prevO..raw.length)
                prevO = o
            }
        }

        // Verify progressive deletion of every character from "1.380649e-23" never violates mapping bounds
        var cur = "1.380649e-23"
        while (cur.isNotEmpty()) {
            val tx = transformScientificNotation(cur)
            for (o in 0..cur.length) {
                val t = tx.offsetMapping.originalToTransformed(o)
                assertTrue(t in 0..tx.transformed.length)
                assertTrue(tx.offsetMapping.transformedToOriginal(t) in 0..cur.length)
            }
            cur = cur.dropLast(1)
        }
    }
}
