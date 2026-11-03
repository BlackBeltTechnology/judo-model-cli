#!/usr/bin/env python3
"""End-to-end tests of the reconstruction tools (recon.sh seed/plan/compare, rebuild.py) on DebateTest.

Needs the CLI standalone jar (mvn -q package -DskipTests). Run:
    python3 .pi/skills/model-reconstruction/test_reconstruction.py
The full rebuild takes about 2 minutes.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..', '..'))
RECON = os.path.join(HERE, 'recon.sh')
REBUILD = os.path.join(HERE, 'rebuild.py')
DEBATE = os.path.join(ROOT, 'src/test/resources/models/DebateTest/model/DebateTest.model')
SCORE = re.compile(r'matched=(\d+) missing=(\d+) extra=(\d+) changed=(\d+) of=(\d+)(?: equivalent=(\d+))?')


def run(*args, cwd=None):
    return subprocess.run(list(args), cwd=cwd, capture_output=True, text=True)


def score(text):
    m = SCORE.search(text)
    assert m, text[-2000:]
    return {k: int(v or 0) for k, v in zip(('matched', 'missing', 'extra', 'changed', 'of', 'equivalent'), m.groups())}


class ReconstructionTest(unittest.TestCase):

    def setUp(self):
        self.dir = tempfile.mkdtemp(prefix='recon-test-')
        self.ref = os.path.join(self.dir, 'ref.model')
        shutil.copy(DEBATE, self.ref)

    def tearDown(self):
        shutil.rmtree(self.dir, ignore_errors=True)

    def test_compare_identical_models(self):
        r = run(RECON, 'compare', self.ref, self.ref)
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        s = score(r.stdout)
        self.assertEqual((s['missing'], s['extra'], s['changed']), (0, 0, 0))
        self.assertEqual(s['matched'], s['of'])

    def test_plan_of_identical_models_is_empty(self):
        r = run(RECON, 'plan', self.ref, self.ref)
        self.assertEqual(0, r.returncode, r.stderr)
        self.assertIn('{"summary":"{}"}', r.stdout.strip().splitlines()[-1])

    def test_member_and_its_inherited_reference_are_equivalent(self):
        """R24: a column bound to the member's InheritedDataFeatureReference is the same binding."""
        other = os.path.join(self.dir, 'other.model')
        with open(self.ref, encoding='utf-8') as f:
            text = f.read()
        # DebateTO view, pros table, column title: member _PV3nUIj2... -> its inherited reference _PV41cIj2...
        rebound = re.sub(r'(<columns[^>]*name="title"[^>]*dataFeature=")_PV3nUIj2Ee2u0fVmwtP5bA(")',
                         r'\1_PV41cIj2Ee2u0fVmwtP5bA\2', text, count=1)
        self.assertNotEqual(text, rebound, 'fixture column not found')
        with open(other, 'w', encoding='utf-8') as f:
            f.write(rebound)
        r = run(RECON, 'compare', self.ref, other, '--limit', '0')
        s = score(r.stdout)
        self.assertEqual((s['missing'], s['extra'], s['changed']), (0, 0, 0), r.stdout)
        self.assertIn('(same member)', r.stdout)

    def test_rebuild_from_empty_seed_matches_reference(self):
        """seed -> rebuild.py waves -> identical model (operations with locked parameters, self-bindings)."""
        work = os.path.join(self.dir, 'work')
        os.makedirs(work)
        model = os.path.join(work, 'DebateTest.model')
        r = run(RECON, 'seed', self.ref, model)
        self.assertEqual(0, r.returncode, r.stderr)
        r = run(sys.executable, REBUILD, self.ref, model, os.path.join(self.dir, 'run'), '--waves', '25')
        self.assertEqual(0, r.returncode, r.stdout[-3000:] + r.stderr[-3000:])
        final = [l for l in r.stdout.splitlines() if l.startswith('final score')]
        self.assertTrue(final, r.stdout[-3000:])
        s = score(final[-1])
        self.assertEqual((s['missing'], s['extra'], s['changed']), (0, 0, 0), final[-1])

        # adopt-ids: the rebuilt model takes the reference's xmi:ids, content unchanged
        adopted = os.path.join(self.dir, 'adopted.model')
        r = run(RECON, 'adopt-ids', self.ref, model, adopted)
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        ids = lambda p: set(re.findall(r'xmi:id="([^"]+)"', open(p, encoding='utf-8').read()))
        self.assertEqual(ids(self.ref), ids(adopted))
        s = score(run(RECON, 'compare', self.ref, adopted).stdout)
        self.assertEqual((s['missing'], s['extra'], s['changed']), (0, 0, 0))


if __name__ == '__main__':
    unittest.main(verbosity=2)
