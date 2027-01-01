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
        self.assertEqual(body.replace("value = ", "value=").replace("\t", " "), compact(body))

    def test_one_space_per_level_with_tabs_in_comments_and_strings_preserved(self):
        value = 'String name="a\tb";'
        comment = "/* kept\n\t\tand preserved */"
        source = "\t" + comment + "\n\t\t" + value + "\n"
        self.assertEqual(" " + comment + "\n  " + value + "\n", compact(source))

    def test_annotations_stay_with_their_declaration(self):
        self.assertEqual("@Value @Builder(toBuilder=true) public class Row{\n int n;}\n",
                         compact("@Value\n@Builder(toBuilder=true)\npublic class Row{\n\tint n;\n}\n"))

    def test_split_expression_and_short_method(self):
        self.assertEqual("int sum(){return a+b;}\n", compact("int sum(){\n\treturn a\n\t\t+ b;\n}\n"))

    def test_braces_fold_around_but_never_join_statements(self):
        body = "class Plan {\nvoid run(){\n\tif(ready){\n\t\tone();\n\t\ttwo();\n\t}\n\tdone();\n}\n}\n"
        self.assertEqual("class Plan{\nvoid run(){if(ready){one();\n  two();}\n done();}}\n", compact(body))
        self.assertEqual("void run(){\n // keep me\n done();}\n",
                         compact("void run(){\n\t// keep me\n\tdone();\n}\n"))

    def test_plan_adapter_is_only_used_by_the_shared_views(self):
        source = "final SetupActions plugin;\n"
        for name in ("SetupView", "EquipmentGrid", "ItemMenus"):
            with self.subTest(name=name):
                if name == "SetupView":
                    # A changed host view must fail before writing a partial mirror.
                    with self.assertRaisesRegex(SystemExit, "review the host display expression"):
                        sync_engine.plan_view("ui/SetupView.java", source)
                else:
                    self.assertEqual("final BestGearSetupPlugin plugin;\n",
                                     sync_engine.plan_view(f"ui/{name}.java", source))
        self.assertEqual(source, sync_engine.plan_view("ui/Other.java", source))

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


class UtilityTest(unittest.TestCase):
    def setUp(self):
        self.name = "calc/Rules.java"
        self.header = "final class Rules {\nprivate Rules(){}\n"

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

    def test_instance_member_constructor_or_initializer_stops_sync(self):
        for member in ("int x;", "\tvoid run(){}", "Rules(int x){}", "static {x=1;}", "{x=1;}"):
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
