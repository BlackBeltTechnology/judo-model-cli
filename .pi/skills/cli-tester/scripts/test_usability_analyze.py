"""Fixture tests for usability-analyze.py (reconstruction-test 8.5).
Run: python3 -m unittest .pi/skills/cli-tester/scripts/test_usability_analyze.py
"""
import importlib.util, os, unittest

spec = importlib.util.spec_from_file_location('ua', os.path.join(os.path.dirname(__file__), 'usability-analyze.py'))
ua = importlib.util.module_from_spec(spec); spec.loader.exec_module(ua)
M = ['-m', '/tmp/x/model/m.model']


def call(args, exit=0, out='', err=''):
    return {'args': M + args, 'exit': exit, 'ms': 100, 'out': out, 'err': err}


class AnalyzeTest(unittest.TestCase):

    def test_recovered_mistake_via_valid_hint(self):
        calls = [
            call(['create', '-t', 'DataMember', '--ns', 'm::E', '-n', 'a', '--set', 'memberType=COMPUTED'], 2,
                 "error memberType: 'COMPUTED' is not valid\nvalid STORED \u00b7 DERIVED \u00b7 TRANSIENT\n"),
            call(['create', '-t', 'DataMember', '--ns', 'm::E', '-n', 'a', '--set', 'memberType=DERIVED'], 0, 'created DataMember m::E.a\n'),
        ]
        rows, s = ua.analyze(calls)
        self.assertEqual(rows[0]['class'], 'agent-mistake')
        self.assertTrue(rows[0]['recovered'])
        self.assertEqual(rows[0]['aid'], 'valid-fix')
        self.assertEqual(s['by_class'], {'agent-mistake': 1})

    def test_cli_defect_stack_trace_and_reference_value(self):
        calls = [
            call(['create', '-t', 'DataField', '--ns', 'm::V'], 1,
                 'Create failed: Cannot invoke "DataFeatureReference.getMember()" because ... is null\n'),
            call(['create', '-t', 'Unit', '--ns', 'm::Mass', '-n', 'gram', '--set', 'rateDividend=0.001'], 2,
                 "error Variable 'in' has an invalid value: Expected a Number input, but it was a 'String'\n"),
        ]
        refvals = {'rateDividend': {'0.001'}, 'name': {'gram'}}
        rows, s = ua.analyze(calls, refvals)
        self.assertEqual([r['class'] for r in rows], ['cli-defect', 'cli-defect'])
        self.assertEqual(len(s['defects']), 2)

    def test_reference_value_in_a_usage_error_is_an_agent_mistake(self):
        calls = [
            call(['create', '-t', 'MeasureDefinitionTerm', '-n', 'terms#0', '--ns', 'm::Area', '-s', 'exponent=2'], 2,
                 "error The variables input contains a field name 'name' that is not defined for input object type 'X'\n"),
            call(['create', '-t', 'MeasureDefinitionTerm', '--ns', 'm::Area', '-s', 'terms#0', '-s', 'exponent=2'], 2,
                 "expected key=value, got 'terms#0'\n"),
        ]
        rows, s = ua.analyze(calls, {'exponent': {'2'}})
        self.assertEqual([r['class'] for r in rows], ['agent-mistake', 'agent-mistake'])

    def test_environment_failure(self):
        rows, s = ua.analyze([call(['status'], 2, 'error no standalone jar; fix mvn -q package -DskipTests\n')])
        self.assertEqual(rows[0]['class'], 'environment')
        self.assertFalse(rows[0]['recovered'])

    def test_help_aid_and_counts(self):
        calls = [
            call(['creat', 'x'], 2, "Unmatched argument at index 2: 'creat'\nDid you mean: create?\n"),
            call(['--help'], 0, 'Usage: ...'),
            call(['creat', 'x'], 0, 'ok'),
        ]
        rows, s = ua.analyze(calls)
        self.assertEqual(rows[0]['aid'], 'help')
        self.assertEqual(s['help_calls'], 1)
        self.assertEqual(s['calls'], 3)


if __name__ == '__main__':
    unittest.main()
