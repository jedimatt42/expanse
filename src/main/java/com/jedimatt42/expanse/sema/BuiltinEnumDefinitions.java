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
                  c("VDP_SCREENMODE_TEXT80X30", 3))));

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
