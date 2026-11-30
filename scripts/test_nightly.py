import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location('nightly', Path(__file__).with_name('nightly.py'))
nightly = importlib.util.module_from_spec(spec)
spec.loader.exec_module(nightly)


class PublicationTest(unittest.TestCase):
    def test_first_build_and_unchanged_commit(self):
        plan = nightly.plan([], 'a' * 40, '2026-11-29', 10, 1)
        self.assertEqual(plan['code'], 10001)
        self.assertEqual(plan['version'], '2026-11-29.10001-aaaaaaaaaaaa')
        release = dict(tag_name=plan['tag'], prerelease=True, draft=False)
        self.assertIsNone(nightly.plan([release], 'a' * 40, '2026-11-30', 11, 1))

    def test_rerun_and_later_changed_commit_increase_code(self):
        old = dict(tag_name='nightly-2026-11-29-90001-bbbbbbbbbbbb', prerelease=True, draft=False)
        self.assertEqual(nightly.plan([old], 'a' * 40, '2026-11-29', 10, 2)['code'], 90002)
        self.assertEqual(nightly.plan([], 'a' * 40, '2026-11-29', 10, 2)['code'], 10002)

    def test_retention_never_targets_stable_drafts_or_foreign_prereleases(self):
        builds = [dict(tag_name=f'nightly-2026-11-29-{n}-aaaaaaaaaaaa',
                       prerelease=True, draft=False) for n in range(1, 33)]
        others = [dict(tag_name='v1.0.0', prerelease=False),
                  dict(tag_name='preview', prerelease=True),
                  dict(tag_name='nightly-2026-11-29-99-bbbbbbbbbbbb', prerelease=True, draft=True)]
        self.assertEqual(nightly.retention(builds + others),
                         ['nightly-2026-11-29-2-aaaaaaaaaaaa', 'nightly-2026-11-29-1-aaaaaaaaaaaa'])

    def test_failed_upload_or_finalization_never_runs_retention(self):
        for failure in ('create', 'edit'):
            calls = []
            def gh(*args):
                calls.append(args)
                if args[1] == failure:
                    raise RuntimeError('GitHub failed')
                return ''
            with self.assertRaises(RuntimeError):
                nightly.publish(dict(tag='tag', sha='sha', code=1, version='version'), Path('build/app.apk'), gh)
            self.assertFalse(any('delete' in call or 'api' in call for call in calls))

    def test_success_finalizes_before_retention(self):
        calls = []
        def gh(*args):
            calls.append(args)
            if args[0] == 'api':
                return __import__('json').dumps([[dict(
                    tag_name=f'nightly-2026-11-29-{n}-aaaaaaaaaaaa',
                    prerelease=True, draft=False) for n in range(1, 32)]])
            return ''
        nightly.publish(dict(tag='tag', sha='sha', code=32, version='version'), Path('dist/app.apk'), gh)
        self.assertEqual(calls[-1], ('release', 'delete', 'nightly-2026-11-29-1-aaaaaaaaaaaa',
                                    '--cleanup-tag', '--yes'))
        self.assertEqual(calls[1], ('release', 'edit', 'tag', '--draft=false', '--prerelease', '--latest=false'))

    def test_exhausted_version_fails_closed(self):
        with self.assertRaises(ValueError):
            nightly.plan([], 'a' * 40, '2026-11-29', 2100001, 1)


class RequiredPlayerGatesTest(unittest.TestCase):
    def test_publication_emulator_filter_runs_player_regressions(self):
        workflow = (Path(__file__).resolve().parents[1] / '.github/workflows/release-gates.yml').read_text()
        import re
        selected = re.search(r'InstrumentationRunnerArguments.class=([^\s]+)', workflow).group(1).split(',')
        self.assertIn('dev.celastrina.app.PlayerTransportTest', selected)
        self.assertIn('dev.celastrina.app.PlaybackPreferencesTest', selected)
