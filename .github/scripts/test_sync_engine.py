"""Safety checks for the source projection used by the standalone planner."""
import pathlib
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[2] / "tools"))
import sync_engine
from sync_engine import compact, without_host_methods


class SyncEngineTest(unittest.TestCase):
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
