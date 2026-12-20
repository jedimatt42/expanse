package com.jedimatt42.expanse.sema;

import com.jedimatt42.expanse.ast.EnumConstant;
import com.jedimatt42.expanse.ast.EnumDefinition;
import com.jedimatt42.expanse.ast.IntegerLiteralExpression;
import com.jedimatt42.expanse.ast.TranslationUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BuiltinEnumDefinitions {
  private static EnumConstant c(String name, int value) {
    return new EnumConstant(name, new IntegerLiteralExpression(Integer.toString(value)));
  }

  private static final List<EnumDefinition> DEFINITIONS =
      List.of(
          new EnumDefinition(
              "VDP_TYPE",
              List.of(
                  c("VDP_F18A", 0xF18A),
                  c("VDP_PICO9918", 0xF198),
                  c("VDP_9938", 0x9938),
                  c("VDP_9958", 0x9958),
                  c("VDP_9918", 0x9918))),
          new EnumDefinition(
              "COLOR",
              List.of(
                  c("COLOR_TRANS", 0x00),
                  c("COLOR_BLACK", 0x01),
                  c("COLOR_MEDGREEN", 0x02),
                  c("COLOR_LTGREEN", 0x03),
                  c("COLOR_DKBLUE", 0x04),
                  c("COLOR_LTBLUE", 0x05),
                  c("COLOR_DKRED", 0x06),
                  c("COLOR_CYAN", 0x07),
                  c("COLOR_MEDRED", 0x08),
                  c("COLOR_LTRED", 0x09),
                  c("COLOR_DKYELLOW", 0x0A),
                  c("COLOR_LTYELLOW", 0x0B),
                  c("COLOR_DKGREEN", 0x0C),
                  c("COLOR_MAGENTA", 0x0D),
                  c("COLOR_GRAY", 0x0E),
                  c("COLOR_WHITE", 0x0F))),
          new EnumDefinition(
              "GFX_MODE",
              List.of(
                  c("GFX_MODE_GRAPHICS1", 0),
                  c("GFX_MODE_TEXT40", 1),
                  c("GFX_MODE_GRAPHICS2", 2),
                  c("GFX_MODE_BITMAP", 2),
                  c("GFX_MODE_MULTICOLOR", 3),
                  c("GFX_MODE_GRAPHICS3", 4),
                  c("GFX_MODE_GRAPHICS4", 5),
                  c("GFX_MODE_GRAPHICS5", 6),
                  c("GFX_MODE_GRAPHICS6", 7),
                  c("GFX_MODE_GRAPHICS7", 8),
                  c("GFX_MODE_TEXT80", 9),
                  c("GFX_MODE_YJK_YAE", 10),
                  c("GFX_MODE_YJK_RGB", 11),
                  c("GFX_MODE_YJK", 12),
                  c("GFX_MODE_F18A_TEXT80X30", 13),
                  c("GFX_MODE_F18A_TEXT80X24", 14),
                  c("GFX_MODE_F18A_TEXT80X48", 15),
                  c("GFX_MODE_F18A_TEXT80X60", 16),
                  c("GFX_MODE_TEXT80X26", 17))),
          new EnumDefinition(
              "GFX_FLAGS",
              List.of(
                  c("GFX_SCREEN_INTERLACED", 0x0001),
                  c("GFX_SCREEN_LOAD_FONT", 0x0002),
                  c("GFX_SPRITE_8X8", 0),
                  c("GFX_SPRITE_8X8_MAG", 1),
                  c("GFX_SPRITE_16X16", 2),
                  c("GFX_SPRITE_16X16_MAG", 3))),
          new EnumDefinition(
              "GFX_RESULT",
              List.of(
                  c("GFX_OK", 0),
                  c("GFX_ERR_INVALID", -1),
                  c("GFX_ERR_UNSUPPORTED", -2),
                  c("GFX_ERR_WRONG_MODE", -3),
                  c("GFX_ERR_RANGE", -4),
                  c("GFX_ERR_BUSY", -5),
                  c("GFX_ERR_NO_VRAM", -6))),
          new EnumDefinition(
              "VAR_RESULT",
              List.of(
                  c("VAR_OK", 0),
                  c("VAR_ERR_INVALID_NAME", 1),
                  c("VAR_ERR_NAME_TOO_LONG", 2),
                  c("VAR_ERR_VALUE_TOO_LONG", 3),
                  c("VAR_ERR_ENV_FULL", 4))),
          new EnumDefinition(
              "GFX_CAPABILITIES",
              List.of(
                  c("GFX_CAP_TEXT", 0x0001),
                  c("GFX_CAP_TILES", 0x0002),
                  c("GFX_CAP_PIXELS", 0x0004),
                  c("GFX_CAP_LINES", 0x0008),
                  c("GFX_CAP_CIRCLES", 0x0010),
                  c("GFX_CAP_PAINT", 0x0020),
                  c("GFX_CAP_COPY", 0x0040),
                  c("GFX_CAP_PAGES", 0x0080),
                  c("GFX_CAP_PALETTE", 0x0100),
                  c("GFX_CAP_SPRITES", 0x0200),
                  c("GFX_CAP_SPRITE_STATUS", 0x0400),
                  c("GFX_CAP_YJK", 0x0800),
                  c("GFX_CAP_ATTRIBUTES", 0x1000),
                  c("GFX_CAP_F18A_GPU", 0x2000))),
          new EnumDefinition("F18A_GPU_VECTOR", List.of(c("F18A_GPU_BLKCPY", 0))),
          new EnumDefinition(
              "GFX_COLOR_MODEL",
              List.of(
                  c("GFX_COLOR_INDEXED", 0),
                  c("GFX_COLOR_DIRECT", 1),
                  c("GFX_COLOR_YJK", 2),
                  c("GFX_COLOR_ATTRIBUTES", 3))),
          new EnumDefinition(
              "GFX_OPERATIONS",
              List.of(
                  c("GFX_OP_PSET", 0),
                  c("GFX_OP_PRESET", 1),
                  c("GFX_OP_AND", 2),
                  c("GFX_OP_OR", 3),
                  c("GFX_OP_XOR", 4),
                  c("GFX_LINE_NORMAL", 0),
                  c("GFX_LINE_BOX", 1),
                  c("GFX_LINE_FILL", 2),
                  c("GFX_COLOR_DEFAULT", -1))),
          new EnumDefinition(
              "DSR_TYPE",
              List.of(
                  c("DSR_TYPE_VARIABLE", 0x10),
                  c("DSR_TYPE_INTERNAL", 0x08),
                  c("DSR_TYPE_OUTPUT", 0x02),
                  c("DSR_TYPE_INPUT", 0x04),
                  c("DSR_TYPE_APPEND", 0x06),
                  c("DSR_TYPE_RELATIVE", 0x01))),
          new EnumDefinition(
              "PATH_OPTIONS",
              List.of(c("PR_OPTIONAL", 0), c("PR_REQUIRED", 1), c("PR_WILDCARD", 2))),
          new EnumDefinition(
              "MOUSE_BUTTON", List.of(c("MB_LEFT", 1), c("MB_RIGHT", 2), c("MB_MID", 4))),
          new EnumDefinition(
              "MOUSE_POINTER_STYLE",
              List.of(
                  c("MP_NORMAL", 0),
                  c("MP_SCROLL_DOWN", 2),
                  c("MP_SCROLL_UP", 3),
                  c("MP_PAGE_DOWN", 4),
                  c("MP_PAGE_UP", 5),
                  c("MP_BUSY", 6))),
          new EnumDefinition("TRANSPORT", List.of(c("TCP", 0), c("TLS", 1))),
          new EnumDefinition(
              "TUI_WIDGET_TYPE",
              List.of(
                  c("TUI_WIDGET_BUTTON", 0),
                  c("TUI_WIDGET_LABEL", 1),
                  c("TUI_WIDGET_LIST", 2),
                  c("TUI_WIDGET_TEXTFIELD", 3),
                  c("TUI_WIDGET_CHECKBOX", 4),
                  c("TUI_WIDGET_PROGRESSBAR", 5))),
          new EnumDefinition(
              "TUI_EVENT_TYPE",
              List.of(
                  c("TUI_EV_NONE", 0),
                  c("TUI_EV_KEY", 1),
                  c("TUI_EV_MOUSE_CLICK", 2),
                  c("TUI_EV_MOUSE_MOVE", 3),
                  c("TUI_EV_WIDGET_ACTIVATED", 4))),
          new EnumDefinition(
              "TUI_BORDER_FLAGS",
              List.of(
                  c("TUI_BF_TOP", 0x01),
                  c("TUI_BF_BOTTOM", 0x02),
                  c("TUI_BF_SIDES", 0x04),
                  c("TUI_BF_ALL", 0x07))),
          new EnumDefinition(
              "KSCAN_MODE",
              List.of(
                  new EnumConstant("KSCAN_MODE_LAST", null),
                  new EnumConstant("KSCAN_MODE_LEFT", null),
                  new EnumConstant("KSCAN_MODE_RIGHT", null),
                  new EnumConstant("KSCAN_MODE_994", null),
                  new EnumConstant("KSCAN_MODE_PASCAL", null),
                  new EnumConstant("KSCAN_MODE_BASIC", null))),
          new EnumDefinition(
              "KSCAN_CODE",
              List.of(
                  c("JOY_LEFT", 0xFC),
                  c("JOY_RIGHT", 0x04),
                  c("JOY_UP", 0x04),
                  c("JOY_DOWN", 0xFC),
                  c("KEY_FCTN_A", 124),
                  c("KEY_FCTN_B", 190),
                  c("KEY_FCTN_C", 96),
                  c("KEY_FCTN_D", 9),
                  c("KEY_FCTN_E", 11),
                  c("KEY_FCTN_F", 123),
                  c("KEY_FCTN_G", 125),
                  c("KEY_FCTN_H", 192),
                  c("KEY_FCTN_I", 63),
                  c("KEY_FCTN_J", 192),
                  c("KEY_FCTN_K", 193),
                  c("KEY_FCTN_L", 194),
                  c("KEY_FCTN_M", 195),
                  c("KEY_FCTN_N", 196),
                  c("KEY_FCTN_O", 39),
                  c("KEY_FCTN_P", 34),
                  c("KEY_FCTN_Q", 197),
                  c("KEY_FCTN_R", 91),
                  c("KEY_FCTN_S", 8),
                  c("KEY_FCTN_T", 93),
                  c("KEY_FCTN_U", 95),
                  c("KEY_FCTN_V", 127),
                  c("KEY_FCTN_W", 126),
                  c("KEY_FCTN_X", 10),
                  c("KEY_FCTN_Y", 198),
                  c("KEY_FCTN_Z", 92),
                  c("KEY_CTRL_A", 129),
                  c("KEY_CTRL_B", 130),
                  c("KEY_CTRL_C", 131),
                  c("KEY_CTRL_D", 132),
                  c("KEY_CTRL_E", 133),
                  c("KEY_CTRL_F", 134),
                  c("KEY_CTRL_G", 135),
                  c("KEY_CTRL_H", 136),
                  c("KEY_CTRL_I", 137),
                  c("KEY_CTRL_J", 138),
                  c("KEY_CTRL_K", 139),
                  c("KEY_CTRL_L", 140),
                  c("KEY_CTRL_M", 141),
                  c("KEY_CTRL_N", 142),
                  c("KEY_CTRL_O", 143),
                  c("KEY_CTRL_P", 144),
                  c("KEY_CTRL_Q", 145),
                  c("KEY_CTRL_R", 146),
                  c("KEY_CTRL_S", 147),
                  c("KEY_CTRL_T", 148),
                  c("KEY_CTRL_U", 149),
                  c("KEY_CTRL_V", 150),
                  c("KEY_CTRL_W", 151),
                  c("KEY_CTRL_X", 152),
                  c("KEY_CTRL_Y", 153),
                  c("KEY_CTRL_Z", 154),
                  c("KEY_LEFT", 8),
                  c("KEY_RIGHT", 9),
                  c("KEY_DOWN", 10),
                  c("KEY_UP", 11),
                  c("KEY_DELETE", 3),
                  c("KEY_INSERT", 4),
                  c("KEY_ERASE", 7),
                  c("KEY_BEGIN", 14),
                  c("KEY_PROCD", 12),
                  c("KEY_AID", 1),
                  c("KEY_BREAK", 2),
                  c("KEY_REDO", 6),
                  c("KEY_BACK", 15),
                  c("KEY_SPACE", 0x20),
                  c("KEY_TILDE", 0x7E),
                  c("KEY_ENTER", 13),
                  c("KEY_QUIT", 145),
                  c("KEY_TAB", 137),
                  c("KEY_ESC", 15))),
          new EnumDefinition(
              "VDP_STATUS",
              List.of(
                  c("VDP_ST_INT", 0x80),
                  c("VDP_ST_5SP", 0x40),
                  c("VDP_ST_COINC", 0x20),
                  c("VDP_ST_MASK", 0x1F))),
          new EnumDefinition(
              "VDP_SCREENMODE",
              List.of(
                  c("VDP_SCREENMODE_GRAPHICS", 0),
                  c("VDP_SCREENMODE_TEXT", 1),
                  c("VDP_SCREENMODE_TEXT80", 2),
                  c("VDP_SCREENMODE_TEXT80X30", 3),
                  c("VDP_SCREENMODE_TEXT80X48", 4),
                  c("VDP_SCREENMODE_TEXT80X60", 5))));

  public static List<EnumDefinition> getDefinitions() {
    return DEFINITIONS;
  }

  public static Map<String, Integer> getAllConstants() {
    Map<String, Integer> result = new LinkedHashMap<>();
    for (EnumDefinition def : DEFINITIONS) {
      int nextValue = 0;
      for (EnumConstant constant : def.constants()) {
        if (constant.value() instanceof IntegerLiteralExpression lit) {
          nextValue = Integer.parseInt(lit.lexeme());
        }
        result.put(constant.name(), nextValue);
        nextValue++;
      }
    }
    return result;
  }

  public static TranslationUnit injectInto(TranslationUnit translationUnit) {
    List<com.jedimatt42.expanse.ast.ExternalDeclaration> allDeclarations = new ArrayList<>();
    allDeclarations.addAll(DEFINITIONS);
    allDeclarations.addAll(translationUnit.declarations());
    return new TranslationUnit(allDeclarations, translationUnit.sourceMap());
  }

  private BuiltinEnumDefinitions() {}
}
