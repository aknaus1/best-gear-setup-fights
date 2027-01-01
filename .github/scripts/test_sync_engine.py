"""Safety checks for the source projection used by the standalone planner."""
import pathlib
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[2] / "tools"))
import sync_engine
from sync_engine import compact, without_host_methods


class SyncEngineTest(unittest.TestCase):
    def test_reviewed_names_preserve_literals_calls_and_qualified_members(self):
        source = 'Gear weapon=kit.weapon;\nweapon.use(weapon()); // weapon\nString name="weapon";\n'
        expected = source.replace("Gear weapon", "Gear main").replace("weapon.use", "main.use")
        self.assertEqual(expected, sync_engine.local_names("calc/Optimizer.java", source))
        with self.assertRaisesRegex(SystemExit, "already used"):
            sync_engine.local_names("calc/Optimizer.java", source + "Gear main;")

    def test_only_infer_single_initialized_reference_locals(self):
        source = ('\tGear a=one();\n\tGear b=null;\n\tGear c=x,d=y;\n\tint[] ids={1,2};\n'
                  '\tint n=1;\n\tString text="{Gear x=y;";\n// {Gear x=y;\n')
        self.assertEqual((source.replace("Gear a", "var a"), 1), sync_engine.inferred_locals(source))

    def test_align_members_preserves_nested_method_and_comment_contents(self):
        source = ('class Outer{\nclass Inner{\n\t/* {\n\t * comment\n\t */\n'
                  '\tvoid run(){\n\t\tshow("}");\n\t}\n}\n}\n')
        expected = source.replace("\t/*", "/*").replace("\tvoid", "void").replace("\t\tshow", "\tshow").replace("\t}", "}")
        self.assertEqual(expected, sync_engine.aligned(source))

    def test_literals_comments_indentation_and_statements_survive(self):
        literal = r'''String value = "\"// <tag> /* x = y */";'''
        body = "\t" + literal + "\n\t// x = y\n\tcount++;\n\t++other;\n"
        self.assertEqual(body.replace("value = ", "value=").replace("\t", ""), compact(body))

    def test_indent_nested_blocks_with_tabs_in_comments_and_strings_preserved(self):
        value = 'String name="a\tb";'
        comment = "/* kept\n\t\tand preserved */"
        source = "\t" + comment + "\n\t\t" + value + "\n"
        self.assertEqual(comment + "\n " + value + "\n", compact(source))

    def test_annotations_stay_with_their_declaration(self):
        self.assertEqual("@Value @Builder(toBuilder=true) public class Row{\nint n;}\n",
                         compact("@Value\n@Builder(toBuilder=true)\npublic class Row{\n\tint n;\n}\n"))

    def test_split_expression_and_short_method(self):
        self.assertEqual("int sum(){return a+b;}\n", compact("int sum(){\n\treturn a\n\t\t+ b;\n}\n"))

    def test_braces_fold_around_but_never_join_statements(self):
        body = "class Plan {\nvoid run(){\n\tif(ready){\n\t\tone();\n\t\ttwo();\n\t}\n\tdone();\n}\n}\n"
        self.assertEqual("class Plan{\nvoid run(){if(ready){one();\n two();}\ndone();}}\n", compact(body))
        self.assertEqual("void run(){\n// keep me\ndone();}\n",
                         compact("void run(){\n\t// keep me\n\tdone();\n}\n"))

    def test_fold_annotations_and_closing_delimiters_without_changing_statements(self):
        text = '@Getter\n@Builder.Default\nprivate int n = 3;\nprivate int m;\n'
        self.assertEqual('@Getter @Builder.Default private int n=3;\nprivate int m;\n', compact(text))
        text = '@Override\n// reason\nvoid run(){\n\tcall(() -> {\n\t\tfirst();\n\t\tsecond();\n\t});\n}\n'
        self.assertEqual('@Override\n// reason\nvoid run(){call(()->{first();\n second();});}\n', compact(text))

    def test_plan_adapter_is_only_used_by_the_shared_views(self):
        source = "final SetupActions plugin;\n"
        for name in ("SetupView", "EquipmentGrid", "ItemMenus"):
            with self.subTest(name=name):
                if name in ("SetupView", "EquipmentGrid"):
                    # A changed host view must fail before writing a partial mirror.
                    with self.assertRaisesRegex(SystemExit, "review the host (display )?expression"):
                        sync_engine.plan_view(f"ui/{name}.java", source)
                else:
                    self.assertEqual("final BestGearSetupPlugin plugin;\n",
                                     sync_engine.plan_view(f"ui/{name}.java", source))
        self.assertEqual(source, sync_engine.plan_view("ui/Other.java", source))

    def test_omitting_labels_keeps_names_in_order_and_rejects_behaviour(self):
        enum = ('package com.bestgearsetup.calc;\nimport lombok.*;\n'
                '@Getter @RequiredArgsConstructor\npublic enum DrainSpecs {\n'
                '/** Default. */ EXPECTED("Expected"), ALL_MISS("Worst case");\n'
                'private final String displayName;\n'
                '@Override public String toString(){return displayName;}\n}\n')
        name = "calc/DrainSpecs.java"
        self.assertIn("EXPECTED,ALL_MISS", sync_engine.planner_settings(name, enum))
        self.assertEqual(enum, sync_engine.planner_settings("calc/SearchMode.java", enum))
        with self.assertRaisesRegex(SystemExit, "host option labels"):
            sync_engine.planner_settings(name, enum.replace("@Override", "void act(){}\n@Override"))

    def test_weapon_poison_keeps_names_and_severity(self):
        name = "calc/WeaponPoison.java"
        choices = 'NONE("None",0),POISON("P",20),POISON_PLUS("P+",25),POISON_PLUS_PLUS("P++",30);'
        self.assertEqual("NONE(0),POISON(20),POISON_PLUS(25),POISON_PLUS_PLUS(30);",
                         sync_engine.planner_settings(name, choices))
        with self.assertRaisesRegex(SystemExit, "review poison options"):
            sync_engine.planner_settings(name, choices.replace("25", "25+1"))

    def test_host_setting_changes_require_review(self):
        for name in ("calc/Limits.java", "calc/Optimizer.java"):
            with self.subTest(name=name), self.assertRaisesRegex(SystemExit, "review the host expression"):
                sync_engine.planner_settings(name, "FillMode fillMode=FillMode.PRAYER;")

    def test_operator_fusion_aborts_sync(self):
        with self.assertRaisesRegex(SystemExit, "change Java tokens"):
            compact("int sum = a + +b;\n")

    def test_imports_are_only_inlined_for_one_reference(self):
        source = ("import java.util.List;\nimport java.util.Map;\nimport java.awt.Color;\n"
                  "import static java.lang.Math.abs;\nimport lombok.Builder.Default;\n"
                  'List<String> labels=List.of("Color");\nMap<String,Integer> values;\n')
        expected = source.replace("import java.util.Map;\n", "").replace("Map<", "java.util.Map<")
        self.assertEqual(expected, sync_engine.compact_imports("Example.java", source))

    def test_only_infer_reviewed_reference_loop_types(self):
        source = ('for(Gear item : items)use(item);\nfor(int id:ids)use(id);\n'
                  'for(Number n:values)use(n);\nfor(Gear item=first();item!=null;item=next())use(item);\n'
                  '// for(Gear item:items)\nString example="for(Gear item:items)";\n')
        self.assertEqual(source.replace("for(Gear item :", "for(var item :"), sync_engine.infer_loop_types(source))

    @patch.dict(sync_engine.VALUE_READS, {"calc/Dps.java": ("r", "dps")})
    def test_plain_getters_but_never_computed_thrall_damage(self):
        source = ('@Value\npublic class Dps {\ndouble dps;\n'
                  'String note="r.getDps()"; // r.getDps()\n'
                  'double amount(){return r.getDps()+thrall.getDps()+ctx.getThrall().getDps();}\n}\n')
        expected = source.replace("double dps;", "public double dps;").replace("return r.getDps()", "return r.dps")
        self.assertEqual((expected, 1), sync_engine.direct_reads("calc/Dps.java", source))
        getter = "public double getDps(){return maxHit/2.0/2.4;}"
        self.assertEqual((getter, 0), sync_engine.direct_reads("calc/Thrall.java", getter))
        with self.assertRaisesRegex(SystemExit, "custom accessor"):
            sync_engine.direct_reads("calc/Dps.java", source + getter.replace("getDps()", "getDps ()"))

    @patch.dict(sync_engine.VALUE_READS, {"calc/Context.java": ("ctx", "monster")})
    def test_only_project_final_fields_of_the_declared_class(self):
        source = "@Getter public class Context {\nprivate final Monster monster;\n}\n"
        self.assertEqual((source.replace("private final", "public final"), 0),
                         sync_engine.direct_reads("calc/Context.java", source))
        for change in (source.replace(" final", ""), source.replace("@Getter", "@Data"),
                       source.replace("Context", "Other"), source.replace("monster;", "target;")):
            with self.subTest(change=change), self.assertRaises(SystemExit):
                sync_engine.direct_reads("calc/Context.java", change)

    @patch.dict(sync_engine.UTILITY, {"Tools.java": 2})
    def test_static_helpers_keep_initializers_and_nested_types(self):
        source = ("public final class Tools {\nprivate Tools(){}\nstatic {\n\tload();\n}\n"
                  'public static String label(){\n\treturn "{";\n}\n'
                  "static final class Nested {\n\tprivate int field;\n}\n}\n")
        expected = (source.replace("public final class Tools {", "@lombok.experimental.UtilityClass\npublic class Tools{")
                    .replace("private Tools(){}\n", "").replace("public static String", "public String"))
        self.assertEqual(expected, sync_engine.utility("Tools.java", source))
        self.assertEqual(source, sync_engine.utility("Other.java", source))
        for change in ("private Tools(){init();}", "private Tools(){}\nint value;",
                       "private Tools(){}\n\tvoid instance(){}", "private Tools(){}\nstatic int added;"):
            with self.subTest(change=change), self.assertRaises(SystemExit):
                sync_engine.utility("Tools.java", source.replace("private Tools(){}", change))

    def test_only_drop_selected_signatures_and_their_docs(self):
        used = "/** Keep. */\nvoid themed(JComponent c,String kind){}\n"
        unused = ("/**\n * Host rendering.\n */\nstatic void themed(JComponent c,ExtraStyle style){\n"
                  "\tif(c!=null){\n\t\tstyle.apply(false);\n\t}\n}\n")
        other = "void builtFont(){}\nvoid label(){}\n"
        self.assertEqual(used, without_host_methods("ui/Controls.java", used + unused + other))

    def test_missing_or_ambiguous_method_aborts_sync(self):
        for text in ("", "void current(){}\nvoid current(int value){}\n"):
            with self.subTest(text=text), self.assertRaisesRegex(SystemExit, "current"):
                without_host_methods("ui/Theme.java", text)

    @patch.dict(sync_engine.VIEW_EDITS, {"View.java": (("select(hold ? before : now)", "select(now)"),)})
    def test_view_requires_each_edit_to_match_once(self):
        view = "if(ready) select(hold ? before : now);"
        self.assertEqual("if(ready) select(now);", sync_engine.plan_view("View.java", view))
        for source in ("", view + view, view.replace("before", "previous")):
            with self.subTest(source=source), self.assertRaisesRegex(SystemExit, "host display expression"):
                sync_engine.plan_view("View.java", source)

    def test_adapter_rewrite_preserves_text_and_other_types(self):
        source = 'SetupActions plugin;\n// SetupActions\nString value="SetupActions";\nMySetupActions other;\n'
        self.assertEqual(source.replace("SetupActions", "BestGearSetupPlugin", 1),
                         sync_engine.plan_view("ui/ItemMenus.java", source))


class ValueTest(unittest.TestCase):
    def test_plain_fields_and_custom_getter_guard(self):
        name = "calc/Style.java"
        source = "@Value\npublic class Style {\nString name;\nType type;\nString stance;\n}\n"
        expected = source.replace("String name;", "public String name;").replace("Type type;", "public Type type;").replace("String stance;", "public String stance;")
        self.assertEqual(expected, sync_engine.value_declarations(name, source))
        for changed in (source.replace("@Value", "@Getter"), source.replace("Type type;", "@NonFinal\nType type;"),
                        source.replace("Type type;", "/*\nType type;\n*/"), source.replace("stance;", "stance, other;"),
                        source.replace("}", "public Type getType(){return null;}\n}")):
            with self.subTest(changed=changed), self.assertRaises(SystemExit):
                sync_engine.value_declarations(name, changed)

    def test_nested_value_fields_are_scoped_to_the_named_class(self):
        source = ("@Value\npublic static class Blend {\n\tDps result;\n\tdouble specsPerKill;\n}\n"
                  "static class Other {\n\tDps result;\n}\n")
        expected = source.replace("Dps result;", "public Dps result;", 1).replace("double specs", "public double specs")
        self.assertEqual(expected, sync_engine.value_declarations("calc/SpecialRotation.java", source))
        with self.assertRaises(SystemExit):
            sync_engine.value_declarations("calc/SpecialRotation.java", source.replace("Dps result;", "", 1))

    def test_projected_reads_keep_computed_getters_other_receivers_and_literals(self):
        text = ('return setup.getDps().getDps()+thrall.getDps()+other.getDps(); // r.getDps()\n'
                'String s="settings.getMode()";\nvar t=kit.getStyle().getType();\n')
        self.assertEqual(text.replace("setup.getDps().getDps()", "setup.dps.dps").replace("getType()", "type"),
                         sync_engine.direct_reads("Example.java", text)[0])


class UtilityTest(unittest.TestCase):
    def setUp(self):
        self.name = "calc/Rules.java"
        self.header = "final class Rules {\nprivate Rules(){}\n"

    @patch.dict(sync_engine.UTILITY, {"calc/Rules.java": 3})
    def test_outer_static_members_only(self):
        code = ('static final int[] IDS={2,4};\n'
                'static final class Rule{\n\tstatic int index;\n\tvoid apply(){}\n}\n'
                'public static String name(){return "static {";}\n}')
        result = sync_engine.utility(self.name, self.header + code)
        self.assertEqual('@lombok.experimental.UtilityClass\nclass Rules{\n'
                         'final int[] IDS={2,4};\n'
                         'static final class Rule{\n\tstatic int index;\n\tvoid apply(){}\n}\n'
                         'public String name(){return "static {";}\n}', result)
        self.assertEqual(self.header + code, sync_engine.utility("Other.java", self.header + code))

    def test_instance_member_constructor_or_instance_initializer_stops_sync(self):
        for member in ("int x;", "\tvoid run(){}", "Rules(int x){}", "{x=1;}"):
            with self.subTest(member=member), self.assertRaises(SystemExit):
                sync_engine.utility(self.name, self.header + member + "\n}")
        with self.assertRaises(SystemExit):
            sync_engine.utility(self.name, "final class Rules {}")

    def test_named_static_imports_are_rejected(self):
        sync_engine.check_imports("import static com.bestgearsetupfights.calc.Rules.*;")
        with self.assertRaisesRegex(SystemExit, "wildcard"):
            sync_engine.check_imports("import static com.bestgearsetupfights.calc.Rules.oneHit;")


@patch.dict(sync_engine.HOST_DISPLAY, {"View.java": ("void picker(", "\tif(show){")})
class OmissionTest(unittest.TestCase):
    def test_omits_only_named_blocks_and_their_comments(self):
        before = ("class View {\n/**\n * Host only.\n */\nvoid picker(){\n\tif(true){\n\t}\n}\n\n"
                  "void details(){\n\t// Other host detail.\n\tif(show){\n\t\tpicker();\n\t}\n\tkeep();\n}\n}\n")
        self.assertEqual("class View {\nvoid details(){\n\tkeep();\n}\n}\n",
                         sync_engine.without_host_display("View.java", before))
        self.assertEqual(before, sync_engine.without_host_display("Other.java", before))

    def test_missing_overloaded_and_unexpected_indentation_stop_sync(self):
        for code in ("", "void picker(){}\nvoid picker(int id){}\n", "void picker(){\nkeep();\n}\n"):
            with self.subTest(code=code), self.assertRaisesRegex(SystemExit, "picker"):
                sync_engine.without_host_display("View.java", code + "\tif(show){\n\t}\n")
