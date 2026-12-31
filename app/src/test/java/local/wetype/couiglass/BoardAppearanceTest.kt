package local.wetype.couiglass

import org.junit.Assert.*
import org.junit.Test

class BoardAppearanceTest {
    @Test fun editingOneChannelRetainsTheOtherTwoAndAlpha() {
        val blue = 0xff4055c5.toInt()
        assertEquals(0xff6355c5.toInt(), replaceChannel(blue, 16, 99))
        assertEquals(0xff40ffc5.toInt(), replaceChannel(blue, 8, 255))
        assertEquals(0xff405500.toInt(), replaceChannel(blue, 0, 0))
    }

    private val host = "com.tencent.wetype.plugin.hld.keyboard.selfdraw."
    private val chinese = host + "S2ChineseQwertyKeyboard"
    private val english = host + "S3EnglishQwertyKeyboard"

    @Test fun defaultsLeaveBothThemesAndOpaqueFallbackAlone() {
        val board = BoardAppearance.read(mapOf(KeyboardSettings.LETTER_CASE to KeyboardSettings.UPPER))
        assertTrue(board.values().isEmpty())
        assertEquals(50, board.blur)
        assertEquals(100, board.highLight)
        assertEquals(1, board.globalRadius)
        assertFalse(board.changesKeys)
        assertSame(KeyAppearance.DEFAULT, board.drawingKey("q"))
        for (dark in listOf(true, false)) {
            assertEquals(CouiPalette.topBarFill(dark, 255), board.key("s").faceColor(dark))
            for (blurred in listOf(true, false))
                assertEquals(CouiPalette.panel(dark, blurred), board.panelColor(dark, blurred))
        }
    }

    @Test fun matchingIsRestrictedToSupportedLayoutsAndKnownKeys() {
        for (letter in 'a'..'z') {
            assertEquals(letter.toString(), BoardAppearance.keyId(chinese, "S2_key_$letter"))
            assertEquals(letter.toString(), BoardAppearance.keyId(english, "S3_key_$letter"))
        }
        for (key in listOf("num", "emoji", "dot", "delete", "enter", "space", "shift")) {
            assertEquals(key, BoardAppearance.keyId(chinese, key))
            assertNull(BoardAppearance.keyId(host + "UnknownKeyboard", key))
        }
        assertEquals("switch", BoardAppearance.keyId(chinese, "chSwitch"))
        assertEquals("switch", BoardAppearance.keyId(english, "enSwitch"))
        assertEquals("q", BoardAppearance.keyId(host + "S9DoublePinQwertyKeyboard", "S2_key_q"))
        assertNull(BoardAppearance.keyId(chinese, "S3_key_s"))
        assertNull(BoardAppearance.keyId(chinese, null))
        assertEquals("at", BoardAppearance.keyId(english, "at"))
        assertNull(BoardAppearance.keyId(chinese, "at"))
        assertNotEquals("delete", BoardAppearance.keyId(host + "S4NumberKeyboard", "delete"))
    }

    @Test fun allKeysRoundTripWithoutOverwritingOtherKeys() {
        val fixed = BoardPages.pageTitles.keys.flatMap { page -> BoardPages.slots(page).map { it.id } }
        assertEquals((fixed + ToolbarLayout.available.map { it.id }).toSet(), BoardAppearance.ids)
        var board = BoardAppearance(BoardTint(rgb = -123456), 0, 76, highLight = 200, globalRadius = 3)
        BoardAppearance.ids.forEachIndexed { i, id ->
            board = board.update(id, KeyAppearance(BoardTint(i % 2 == 0, -i - 1), i % 101, 70 + i % 41,
                BoardTint(i % 3 == 0, -i - 2), 100 - i % 101, 50 + i % 101,
                if (BoardAppearance.isLetter(id)) i % 3 else -1, radius = i * 2 % 101, highlight = i % 201))
        }
        val restored = BoardAppearance.read(board.values())
        assertEquals(board, restored)
        val reset = restored.update("q", KeyAppearance.DEFAULT)
        assertEquals(restored.key("w"), reset.key("w"))
        assertFalse(reset.values().keys.any { it.startsWith("appearance.q.") })
        assertEquals(86, reset.radiusPercent("q"))
    }

    @Test fun repeatedSliderAndCopyValuesKeepTheSnapshotAndPreviouslyResolvedKeys() {
        val initial = BoardAppearance(globalRadius = 3).update("q", KeyAppearance(size = 85))
        val resolved = initial.drawingKey("q")
        assertSame(initial, initial.update("q", KeyAppearance(size = 85)))
        assertSame(initial, initial.update("z", KeyAppearance.DEFAULT))
        val copied = initial.copyKey("q", "w")
        assertSame(copied, copied.copyKey("q", "w"))
        assertSame(resolved, copied.drawingKey("w"))
        assertSame(resolved, copied.copy(blur = 94).drawingKey("q"))
        assertFalse(copied.changesInk)
        val changed = copied.update("w", copied.key("w").copy(textSize = 75))
        assertTrue(changed.changesInk)
        assertFalse(copied.changesInk)
        assertSame(resolved, changed.drawingKey("q"))
        assertEquals(75, changed.drawingKey("w").textSize)
    }

    @Test fun cachedInheritanceDoesNotAffectOlderSnapshotsOrPersistAPreset() {
        val first = BoardAppearance(globalRadius = 0).update("q", KeyAppearance(size = 84))
        val second = first.copy(globalRadius = BoardAppearance.CUSTOM, customRadius = 91)
        val defaults = second.copy(globalRadius = 1)
        val saved = first.values()
        val hash = first.hashCode()
        repeat(3) {
            assertEquals(0, first.drawingKey("q").radius)
            assertEquals(91, second.drawingKey("q").radius)
            assertSame(first.key("q"), defaults.drawingKey("q"))
            assertNull(defaults.drawingKey("q").radius)
        }
        assertEquals(saved, first.values())
        assertEquals(hash, first.hashCode())
        assertFalse("appearance.q.radius" in saved)
        assertEquals(first, BoardAppearance.read(saved))
    }

    private fun changes(before: BoardAppearance, after: BoardAppearance): Map<String, Any?> = buildMap {
        after.changesSince(before) { name, value ->
            assertFalse("Duplicate edit for $name", containsKey(name))
            put(name, value)
        }
    }

    @Test fun customizationSwitchesStartClosedWithoutSavingDefaultFields() {
        val board = BoardAppearance.DEFAULT
        assertFalse(board.panel.enabled)
        assertFalse(board.key("q").face.enabled)
        assertFalse(board.key("delete").ink.enabled)
        for (part in Extra.entries) {
            val style = board.extra(part)
            assertFalse(style.enabled)
            assertFalse(style.key.face.enabled)
            assertFalse(style.key.ink.enabled)
            assertEquals("自定义${part.noun}", part.title)
        }
        assertEquals("自定义候选词", Extra.WORDS.title)
        assertTrue(board.values().isEmpty())
    }

    @Test fun legacyRgbStillAppliesUnlessExplicitlyDisabledAndCanBeCopiedOverOldOffFlags() {
        val legacy = mutableMapOf<String, Any>(
            "appearance.rgb" to -123,
            "appearance.q.rgb" to -456,
            "appearance.q.ink.enabled" to 0, "appearance.q.ink.rgb" to -789,
            "appearance.w.enabled" to 0,
            "appearance.word_style.active" to 1, "appearance.word_style.ink.rgb" to -987,
        )
        val before = BoardAppearance.read(legacy)
        assertEquals(BoardTint(true, -123), before.panel)
        assertEquals(BoardTint(true, -456), before.key("q").face)
        assertEquals(BoardTint(false, -789), before.key("q").ink)
        assertEquals(BoardTint(true, -987), before.candidates?.ink)
        assertEquals(KeyAppearance.DEFAULT, before.key("w"))
        val after = before.copyKey("q", "w")
        for ((name, value) in changes(before, after)) {
            if (value == null) legacy.remove(name) else legacy[name] = value
        }
        assertEquals(after.values(), legacy)
        assertEquals(before.key("q"), BoardAppearance.read(legacy).key("w"))
    }

    @Test fun tintChangesRoundTripBetweenEveryCombinationOfRgbAndSwitchState() {
        val states = listOf(BoardTint(), BoardTint(true), BoardTint(false, -345), BoardTint(rgb = -345),
            BoardTint(false, -678), BoardTint(rgb = -678))
        fun snapshot(tint: BoardTint): BoardAppearance {
            val key = KeyAppearance(face = tint, ink = tint)
            return BoardAppearance(panel = tint).update("q", key).update(Extra.MENU, ExtraStyle(true, key))
        }
        for (from in states) for (to in states) {
            val before = snapshot(from)
            val after = snapshot(to)
            val stored = before.values().toMutableMap()
            for ((name, value) in changes(before, after)) {
                if (value == null) stored.remove(name) else stored[name] = value
            }
            assertEquals("$from -> $to", after.values(), stored)
            assertEquals("$from -> $to", after, BoardAppearance.read(stored))
        }
        assertEquals(mapOf("appearance.enabled" to 1), BoardAppearance(panel = BoardTint(true)).values())
        assertEquals(mapOf("appearance.rgb" to -345), BoardAppearance(panel = BoardTint(rgb = -345)).values())
    }

    @Test fun optionalLayersCanBeHiddenRestoredAndClearedIndependently() {
        val initial = BoardAppearance(blur = 24)
        val words = KeyAppearance(textSize = 136, textAlpha = 77, ink = BoardTint(rgb = -1234))
        val popup = KeyAppearance(size = 82, opacity = 59, radius = 12, highlight = 168)
        val on = initial.update(Extra.WORDS, ExtraStyle(true, words))
            .update(Extra.BUBBLE, ExtraStyle(true, popup)).update(Extra.MENU, ExtraStyle(true))
        val paused = on.update(Extra.WORDS, ExtraStyle(false, words))
        assertEquals(mapOf("appearance.word_style.active" to null), changes(on, paused))
        val restored = BoardAppearance.read(paused.values())
        assertNull(restored.candidates)
        assertEquals(popup, restored.bubble)
        assertEquals(KeyAppearance.DEFAULT, restored.longPress)
        assertEquals(on, restored.update(Extra.WORDS, restored.extra(Extra.WORDS).copy(enabled = true)))
        assertFalse(restored.changesKeys)
        val cleared = Extra.entries.fold(restored) { board, part -> board.update(part, ExtraStyle.DEFAULT) }
        assertEquals(initial, cleared)
        assertEquals(mapOf("appearance.blur" to 24), cleared.values())
    }

    @Test fun fullSnapshotAndIncrementalResetPreserveOnlyValidLabelAndIconOverrides() {
        val before = BoardAppearance.DEFAULT
        val next = before.update("q", KeyAppearance(label = "月🌙"))
            .update("delete", KeyAppearance(icon = 30))
            .update("tool_keyboard", KeyAppearance(label = "工具", icon = 4))
        val values = next.values()
        assertEquals("月🌙", values["appearance.q.label"])
        assertEquals(30, values["appearance.delete.icon"])
        val loaded = BoardAppearance.read(values + mapOf("appearance.w.label" to "too many chars",
            "appearance.logo.icon" to 999, "appearance.tray_symbols.label" to "x",
            "appearance.candidate_pinyin.icon" to 1, "appearance.menu_style.label" to "x"))
        assertEquals(next, loaded)
        assertTrue(loaded.changesContent)
        assertTrue(loaded.changesInk)
        assertEquals(values.mapValues { null }, changes(loaded, before))
        assertFalse(BoardAppearance.read(emptyMap<String, Any>()).changesContent)
    }

    @Test fun copyRetainsDestinationContentUnlessExplicitlyRequestedAndCompatible() {
        val source = KeyAppearance(label = "甲", textAlpha = 71, icon = 3)
        val original = BoardAppearance.DEFAULT.update("tool_keyboard", source)
            .update("q", KeyAppearance(label = "乙")).update("delete", KeyAppearance(icon = 2))
        assertEquals(source.copy(label = "乙", icon = 0), original.copyKey("tool_keyboard", "q").key("q"))
        assertEquals(source.copy(label = null, icon = 2), original.copyKey("tool_keyboard", "delete").key("delete"))
        assertEquals(source.forChild(true), original.copyKey("tool_keyboard", "q", true).key("q"))
        assertEquals(source.forChild(false), original.copyKey("tool_keyboard", "delete", true).key("delete"))
        assertEquals(source, original.copyKey("tool_keyboard", "choose_full", true).key("choose_full"))
        assertEquals(KeyAppearance(textAlpha = 71), original.copyKey("tool_keyboard", "candidate_pinyin", true)
            .key("candidate_pinyin"))
    }

    @Test fun sharedActionsKeepTheTextAndIconSpecificToTheirVisibleRole() {
        val initial = BoardAppearance.DEFAULT.update("shift", KeyAppearance(label = "选词", icon = 7))
            .update("pad_back", KeyAppearance(label = "返回", icon = 4))
        val text = initial.copyKey("shift", "pad_back", true, "composing", "pad9")
        assertEquals(KeyAppearance(label = "选词", icon = 4), text.key("pad_back"))
        val icon = initial.copyKey("shift", "pad_back", true, "home", "pad")
        assertEquals(KeyAppearance(label = "返回", icon = 7), icon.key("pad_back"))
        assertEquals(initial, initial.copyKey("shift", "pad_back", true, "composing", "pad"))
        assertEquals(initial, BoardAppearance.read(initial.values()))
        assertEquals("tool_hide", PanelKeys.editor(64))
        assertTrue(KeyContent.mixed("tool_hide"))
        assertFalse(KeyContent.mixed("hide"))
    }

    @Test fun selectedWordFrameSharesTheWordsSwitchButKeepsItsOwnMaterial() {
        val chip = KeyAppearance(face = BoardTint(rgb = -9123), radius = 0, highlight = 185,
            opacity = 40, size = 92, ink = BoardTint(rgb = -3412), textSize = 121)
        val custom = BoardAppearance.DEFAULT.update(Extra.WORDS, ExtraStyle(true, chip))
        val restored = BoardAppearance.read(custom.values())
        assertEquals(chip, restored.candidates)
        assertFalse(restored.changesKeys)
        assertEquals(102, chip.faceColorFrom(0x88eeeeee.toInt()) ushr 24)
        assertEquals(255, chip.inkColor(-1) ushr 24)
        assertNull(restored.bubble)
        assertNull(restored.longPress)
    }

    @Test fun editsOnlyEmitPropertiesThatChangedOrWereCleared() {
        val base = BoardAppearance(globalRadius = 2, theme = 1, floatingCorner = 0)
            .update("q", KeyAppearance(face = BoardTint(false, -234), letterCase = 2))
            .update("w", KeyAppearance(size = 90, radius = 88, textAlpha = 0))
        val adjusted = base.copy(theme = 0, floatingCorner = null, highLight = 0)
        assertEquals(mapOf(BoardAppearance.THEME to null, BoardAppearance.FLOAT_CORNER to null,
            "appearance.highlight" to 0), changes(base, adjusted))
        val copied = adjusted.copyKey("q", "w")
        assertEquals(mapOf("appearance.w.enabled" to 0, "appearance.w.rgb" to -234,
            "appearance.w.size" to null, "appearance.w.radius" to null, "appearance.w.ink.opacity" to null,
            "appearance.w.case" to 2), changes(adjusted, copied))
        assertTrue(changes(copied, BoardAppearance.read(copied.values())).isEmpty())
        assertEquals(mapOf("appearance.w.size" to 81),
            changes(copied, copied.update("w", copied.key("w").copy(size = 81))))
    }

    @Test fun applyingAndUndoingEditsRestoresAllFieldsIncludingDormantColors() {
        val empty = BoardAppearance.DEFAULT
        val full = BoardAppearance(panel = BoardTint(false, -21), opacity = 0, blur = 0,
            highLight = 200, theme = 2, globalRadius = BoardAppearance.CUSTOM, customRadius = 0,
            topCorner = 100, floatingCorner = 0)
            .update("a", KeyAppearance(BoardTint(false, -10), 0, 101, BoardTint(false, -22),
                0, 150, 0, radius = 0, highlight = 0))
        val copied = full.copyKey("a", "b")
        val reset = copied.update("a", KeyAppearance.DEFAULT)
        val prefs = mutableMapOf<String, Any>("unrelated" to 3)
        var previous = empty
        for (next in listOf(full, copied, reset, copied, full, empty)) {
            for ((name, value) in changes(previous, next)) {
                if (value == null) prefs.remove(name) else prefs[name] = value
            }
            assertEquals(next, BoardAppearance.read(prefs))
            assertEquals(next.values() + ("unrelated" to 3), prefs)
            previous = next
        }
    }

    @Test fun copyIncludesDormantTintsAndInheritedRadiusAndKeepsPagesIndependent() {
        val source = KeyAppearance(BoardTint(false, 0xff66ffaa.toInt()), 0, 85,
            BoardTint(true, 0xffaaff33.toInt()), 43, 122, KeyboardSettings.UPPER, highlight = 176)
        val original = BoardAppearance(blur = 17, globalRadius = 3, theme = 2)
            .update("q", source).update("x", KeyAppearance(radius = 0))
        val digit = BoardAppearance.keyId(host + "S13ChineseNumberSymbolKeyboard", "S12_key_1")!!
        val en = BoardAppearance.keyId(host + "S12EnglishNumberSymbolKeyboard", "S12_key_1")!!
        val edited = original.copyKey("q", "x").copyKey("q", digit).copyKey("q", "dock")
        assertEquals(edited, BoardAppearance.read(edited.values()))
        assertEquals(source, edited.key("x"))
        assertEquals(86, edited.radiusPercent("x"))
        assertEquals(source.copy(letterCase = -1), edited.key(digit))
        assertEquals(source.copy(letterCase = -1), edited.key("dock"))
        assertEquals(KeyAppearance.DEFAULT, edited.key(en))
        assertEquals(17, edited.blur)
        assertEquals(2, edited.theme)
        assertSame(edited, edited.copyKey("x", "x"))
        assertSame(edited, edited.copyKey("missing", "q"))
        assertSame(edited, edited.copyKey("q", "missing"))
        assertEquals(original.update("x", KeyAppearance.DEFAULT), edited.copyKey("e", "x")
            .copyKey("e", digit).copyKey("e", "dock"))
    }

    @Test fun themeCanFollowOrOverrideBothSkinsWithNoPerKeyChanges() {
        for (theme in 0..2) {
            val board = BoardAppearance.read(BoardAppearance(theme = theme).values())
            assertEquals(theme == 2, board.dark(false))
            assertEquals(theme != 1, board.dark(true))
            assertFalse(board.changesKeys)
        }
        assertEquals(BoardAppearance.DEFAULT, BoardAppearance.read(mapOf(BoardAppearance.THEME to 3)))
    }

    @Test fun dockedTopAndFloatingCornersHaveSeparateDefaultsAndRanges() {
        val original = BoardAppearance.DEFAULT
        assertEquals(60f, original.topCornerPx(3f, 240f), 0f)
        assertEquals(41f, original.floatingCornerPx(3f, 41f, 240f), 0f)
        for (i in 0..100) {
            val board = BoardAppearance(topCorner = i, floatingCorner = 100 - i)
            val saved = BoardAppearance.read(board.values())
            assertEquals(board, saved)
            assertEquals(i * 1.2f, saved.topCornerPx(3f, 240f), .001f)
            assertEquals((100 - i) * 1.2f, saved.floatingCornerPx(3f, 41f, 240f), .001f)
            assertTrue(saved.floatingCornerPx(3f, 41f, 13f) <= 13f)
            assertFalse(saved.changesKeys)
        }
        val extreme = BoardAppearance.read(mapOf(BoardAppearance.FLOAT_CORNER to -1, BoardAppearance.TOP_CORNER to 207))
        assertEquals(0f, extreme.floatingCornerPx(3f, 41f, 240f), 0f)
        assertEquals(100, extreme.topCorner)
        assertNull(BoardAppearance.read(extreme.copy(floatingCorner = null).values()).floatingCorner)
    }

    @Test fun highlightsAreIndependentAndDoNotOverflowFallbackAlpha() {
        val custom = BoardAppearance(highLight = 178).update("w", KeyAppearance(highlight = 0))
        val read = BoardAppearance.read(custom.values() + mapOf("appearance.q.highlight" to 458))
        assertEquals(178, read.highLight)
        assertEquals(0, read.drawingKey("w").highlight)
        assertEquals(200, read.drawingKey("q").highlight)
        assertEquals(100, read.drawingKey("e").highlight)
        assertEquals(0, KeySurface.edgeColor(-1, 255, 0) ushr 24)
        assertEquals(0x66777777, KeySurface.edgeColor(0x66777777, 255, 100))
        assertEquals(0x80777777.toInt(), KeySurface.edgeColor(0xad777777.toInt(), 128, 200))
    }

    @Test fun presetsReachAllKeysWithoutCreatingPerKeySettings() {
        for ((preset, expected) in listOf(0, null, 72, 86, 100).withIndex()) {
            val board = BoardAppearance(globalRadius = preset)
            assertTrue(board.keys.isEmpty())
            assertEquals(preset != 1, board.changesKeys)
            assertFalse(board.changesInk)
            if (preset != 1) assertEquals(mapOf(BoardAppearance.GLOBAL_RADIUS to preset), board.values())
            for (id in BoardAppearance.ids) {
                assertNull(board.key(id).radius)
                if (PanelParts.segment(id)) {
                    assertNull(board.drawingKey(id).radius)
                    assertEquals(100, board.radiusPercent(id))
                } else {
                    assertEquals(expected, board.drawingKey(id).radius)
                    if (expected != null) assertEquals(expected, board.radiusPercent(id))
                }
            }
        }
    }

    @Test fun defaultRadiusKeepsOriginalDpCapAfterResizing() {
        val board = BoardAppearance.DEFAULT
        assertEquals(56, board.radiusPercent("a"))
        assertEquals(50, board.radiusPercent("space"))
        assertEquals(56, board.update("space", KeyAppearance(size = 70)).radiusPercent("space"))
        assertEquals(30f, KeySurface.radius(334f, 130f, 3f, board.drawingKey("space")), 0f)
        assertEquals(25.76f, KeySurface.radius(92f, 130f, 3f, board.drawingKey("a")), .001f)
    }

    @Test fun explicitZeroAndInheritedRadiusAreDistinctAcrossPresetChanges() {
        val board = BoardAppearance(globalRadius = 4)
            .update("q", KeyAppearance(radius = 0))
            .update("w", KeyAppearance(size = 80))
            .update("logo", KeyAppearance(radius = 41))
        val next = BoardAppearance.read(board.values()).copy(globalRadius = 2)
        assertEquals(0, next.radiusPercent("q"))
        assertEquals(72, next.radiusPercent("w"))
        assertEquals(80, next.drawingKey("w").size)
        assertEquals(41, next.radiusPercent("logo"))
        assertFalse(next.values().containsKey("appearance.w.radius"))
        assertEquals(72, next.update("q", KeyAppearance.DEFAULT).radiusPercent("q"))
    }

    @Test fun cornerRadiusAndWeightRemainContinuousFromSquareToCapsule() {
        var previous = 0f
        var weight = CouiCorners.WEIGHT
        for (percent in 0..100) {
            val key = KeyAppearance(radius = percent)
            val radius = KeySurface.radius(334f, 130f, 3f, key)
            assertTrue(radius in previous..65f)
            assertEquals(radius, KeySurface.radius(130f, 334f, 3f, key), 0f)
            assertEquals(percent * .65f, radius, .0001f)
            assertTrue(KeySurface.weight(key) in 2f..weight)
            if (percent >= 72) assertEquals(2f, KeySurface.weight(key), 0f)
            previous = radius
            weight = KeySurface.weight(key)
        }
        assertEquals(65f, previous, 0f)
    }

    @Test fun panelHighlightIsIndependentOfBlurAndKeySettings() {
        for (percent in listOf(0, 1, 100, 161, 200)) {
            val board = BoardAppearance.read(BoardAppearance(highLight = percent).values())
            assertEquals(percent, board.highLight)
            assertEquals(50, board.blur)
            assertFalse(board.changesKeys)
        }
        val clamped = BoardAppearance.read(mapOf("appearance.highlight" to 255, "appearance.radius" to 20,
            "appearance.q.radius" to -10, "appearance.enter.radius" to 180))
        assertEquals(200, clamped.highLight)
        assertEquals(BoardAppearance.CUSTOM, clamped.globalRadius)
        assertEquals(0, clamped.radiusPercent("q"))
        assertEquals(100, clamped.radiusPercent("enter"))
        assertEquals(0, BoardAppearance.read(mapOf("appearance.highlight" to -1)).highLight)
    }

    @Test fun customGlobalRadiusSurvivesPresetSwitchesAndKeyResets() {
        for (percent in listOf(0, 1, 43, 56, 99, 100)) {
            val custom = BoardAppearance(globalRadius = BoardAppearance.CUSTOM, customRadius = percent)
                .update("q", KeyAppearance(radius = 13)).update("space", KeyAppearance(size = 90))
            val preset = BoardAppearance.read(custom.copy(globalRadius = 4).values())
            assertEquals(100, preset.radiusPercent("space"))
            assertEquals(13, preset.radiusPercent("q"))
            val restored = BoardAppearance.read(preset.copy(globalRadius = BoardAppearance.CUSTOM).values())
            assertEquals(13, restored.radiusPercent("q"))
            assertEquals(percent, restored.radiusPercent("space"))
            assertEquals(percent, restored.radiusPercent("logo"))
            assertEquals(percent, restored.update("q", KeyAppearance.DEFAULT).radiusPercent("q"))
        }
    }

    @Test fun disablingTintKeepsColorForLaterAndOpacityIndependent() {
        val blue = 0xff2255ff.toInt()
        val base = KeyAppearance(face = BoardTint(false, blue), opacity = 0,
            ink = BoardTint(rgb = blue), textAlpha = 50)
        assertEquals(0x00f5f5f5, base.faceColor(false))
        assertEquals(0x402255ff, base.inkColor(0x80ffffff.toInt()))
        assertEquals(0x002255ff, base.copy(face = base.face.copy(enabled = true)).faceColor(false))
        assertEquals(0, base.copy(textAlpha = 0).inkColor(-1) ushr 24)
        assertEquals(blue, base.copy(opacity = 100, face = BoardTint(rgb = blue)).faceColor(true))
    }

    @Test fun globalShiftAndLetterOverridesStayIndependent() {
        val board = BoardAppearance().update("q", KeyAppearance(letterCase = KeyboardSettings.UPPER))
            .update("w", KeyAppearance(letterCase = KeyboardSettings.FOLLOW_SHIFT))
        val global = KeyboardSettings.LOWER
        assertEquals(KeyboardSettings.UPPER, board.key("q").caseOr(global))
        assertEquals(KeyboardSettings.FOLLOW_SHIFT, board.key("w").caseOr(global))
        assertEquals(global, board.key("e").caseOr(global))
    }

    @Test fun outOfRangeAndUnrelatedSettingsAreSafe() {
        val board = BoardAppearance.read(mapOf("appearance.q.size" to 500,
            "appearance.q.ink.size" to -1, "appearance.q.ink.opacity" to 1234,
            "appearance.q.opacity" to "bad", "appearance.emoji.case" to 1,
            "appearance.unknown.size" to 75, "appearance.blur" to -5))
        assertEquals(110, board.key("q").size)
        assertEquals(50, board.key("q").textSize)
        assertEquals(100, board.key("q").textAlpha)
        assertNull(board.key("q").opacity)
        assertEquals(setOf("q"), board.keys.keys)
        assertEquals(0, board.blur)
    }
}
