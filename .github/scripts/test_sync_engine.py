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
        self.assertEqual(body.replace("value = ", "value="), compact(body))

    def test_split_expression_and_short_method(self):
        self.assertEqual("int sum(){return a+b;}\n", compact("int sum(){\n\treturn a\n\t\t+ b;\n}\n"))

    def test_braces_fold_around_but_never_join_statements(self):
        body = "class Plan {\nvoid run(){\n\tif(ready){\n\t\tone();\n\t\ttwo();\n\t}\n\tdone();\n}\n}\n"
        self.assertEqual("class Plan{\nvoid run(){if(ready){one();\n\t\ttwo();}\n\tdone();}}\n", compact(body))
        self.assertEqual("void run(){\n\t// keep me\n\tdone();}\n",
                         compact("void run(){\n\t// keep me\n\tdone();\n}\n"))

    def test_fold_annotations_and_closing_delimiters_without_changing_statements(self):
        text = '@Getter\n@Builder.Default\nprivate int n = 3;\nprivate int m;\n'
        self.assertEqual('@Getter @Builder.Default private int n=3;\nprivate int m;\n', compact(text))
        text = '@Override\n// reason\nvoid run(){\n\tcall(() -> {\n\t\tfirst();\n\t\tsecond();\n\t});\n}\n'
        self.assertEqual('@Override\n// reason\nvoid run(){call(()->{first();\n\t\tsecond();});}\n', compact(text))

    def test_plan_adapter_is_only_used_by_the_shared_views(self):
        source = "final SetupActions plugin;\n"
        for name in ("SetupView", "EquipmentGrid", "ItemMenus"):
            with self.subTest(name=name):
                if name in ("SetupView", "EquipmentGrid"):
                    # A changed host view must fail before writing a partial mirror.
                    with self.assertRaisesRegex(SystemExit, "review the host expression"):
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

    @patch.dict(sync_engine.READ_FIELDS, {"calc/Dps.java": "dps"})
    def test_plain_getters_but_never_computed_thrall_damage(self):
        source = ('@Value\npublic class Dps {\ndouble dps;\n'
                  'String note="r.getDps()"; // r.getDps()\n'
                  'double amount(){return r.getDps()+thrall.getDps()+ctx.getThrall().getDps();}\n}\n')
        expected = source.replace("double dps;", "public double dps;").replace("return r.getDps()", "return r.dps")
        self.assertEqual((expected, 1), sync_engine.direct_reads("calc/Dps.java", source))
        getter = "public double getDps(){return maxHit/2.0/2.4;}"
        self.assertEqual((getter, 0), sync_engine.direct_reads("calc/Thrall.java", getter))
        with self.assertRaisesRegex(SystemExit, "custom accessor"):
            sync_engine.direct_reads("calc/Other.java", getter.replace("getDps()", "getDps ()"))

    @patch.dict(sync_engine.READ_FIELDS, {"calc/Context.java": "monster"})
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
        expected = (source.replace("public final class", "@lombok.experimental.UtilityClass\npublic class")
                    .replace("private Tools(){}\n", "").replace("public static String", "public String"))
        self.assertEqual(expected, sync_engine.utility_class("Tools.java", source))
        self.assertEqual(source, sync_engine.utility_class("Other.java", source))
        for change in ("private Tools(){init();}", "private Tools(){}\nint value;",
                       "private Tools(){}\n\tvoid instance(){}", "private Tools(){}\nstatic int added;"):
            with self.subTest(change=change), self.assertRaisesRegex(SystemExit, "static helper"):
                sync_engine.utility_class("Tools.java", source.replace("private Tools(){}", change))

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
