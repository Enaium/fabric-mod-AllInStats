/*
 * Copyright (c) 2026 Enaium
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package cn.enaium.allinstats.gui

import cn.enaium.allinstats.AllInStats
import cn.enaium.allinstats.i18n.I18n
import cn.enaium.fabric.imgui.font.ImGuiFonts
import imgui.ImFont
import imgui.ImGui
import imgui.ImGuiIO
import java.util.Locale

/**
 * The default ImGui font has no glyphs outside of latin-1, so a font of the system that can render
 * the selected language is loaded into the atlas by [ImGuiFonts].
 *
 * The font of the interface is pushed around the windows of this mod ([push] and [pop]) instead of
 * replacing the default font of the context, otherwise every other window of the game would use it
 * as well.
 *
 * @author Enaium
 */
object StatsFonts {
    private const val FONT_SIZE = 17f

    /**
     * The font of the interface, `null` while no font of the system could be used.
     */
    private var font: ImFont? = null

    /**
     * The context the font was built for, a font is freed with the context and the fonts have to be
     * built again for the atlas of another one.
     */
    private var context = 0L

    fun install(io: ImGuiIO) {
        val atlas = io.fonts
        if (font != null && context == ImGui.getCurrentContext().ptr && atlas.isBuilt()) {
            return
        }
        context = ImGui.getCurrentContext().ptr
        // the default font stays the default of the context, the interface pushes its own font
        font = ImGuiFonts.load(
            atlas, ImGuiFonts.Request(FONT_SIZE, null, locale(), "AllInStats")
        )
    }

    /**
     * The interface is shipped in english and chinese and the names of the objects are translated
     * with the language of the game, so a font that can render them is picked from the selected
     * languages and not only from the language of the operating system.
     */
    private fun locale(): Locale {
        val game = AllInStats.gameLanguage
        if (game.startsWith("zh") || I18n.language.startsWith("zh")) {
            return Locale.SIMPLIFIED_CHINESE
        }
        if (game.startsWith("ja")) {
            return Locale.JAPANESE
        }
        if (game.startsWith("ko")) {
            return Locale.KOREAN
        }
        return Locale.getDefault()
    }

    /**
     * Uses the font of the interface for the windows that are drawn until [pop].
     */
    fun push() {
        font?.also { ImGui.pushFont(it, FONT_SIZE) }
    }

    fun pop() {
        if (font != null) {
            ImGui.popFont()
        }
    }

    /**
     * The font of the interface, only used to check that it is not the default font of the context.
     */
    internal fun fontPointer(): Long = font?.ptr ?: 0L
}
