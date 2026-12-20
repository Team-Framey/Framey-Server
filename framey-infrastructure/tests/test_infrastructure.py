import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]

def load(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

changes = load('changes', '.github/scripts/ai/compound/compound-changes.py')
runtime = load('runtime', 'framey-infrastructure/scripts/verification/verify-runtime.py')
snapshot = load('snapshot', 'framey-infrastructure/scripts/rollback/snapshot-dev.py')

class CompoundChangesTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.git('init', '-q')
        self.git('config', 'user.email', 'test@example.invalid')
        self.git('config', 'user.name', 'test')
        self.old = self.root / 'claude-review-docs/old.md'
        self.old.parent.mkdir(parents=True)
        self.old.write_text('---\nissue: 10\n---\n' + 'existing knowledge\n' * 40)
        self.commit()
        self.base = self.git('rev-parse', 'HEAD')

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def commit(self):
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')

    def paths(self):
        head = self.git('rev-parse', 'HEAD')
        original = subprocess.check_output
        with patch.object(changes.subprocess, 'check_output', wraps=original) as command:
            command.side_effect = lambda args, **kwargs: original(args, cwd=self.root, **kwargs)
            return changes.changed_paths(self.base, head)

    def test_pure_move_is_not_new_evidence_and_preserves_issue(self):
        destination = self.root / 'docs/claude-review-docs/solutions/infrastructure/moved.md'
        destination.parent.mkdir(parents=True)
        self.old.rename(destination)
        self.commit()
        self.assertEqual([], self.paths())
        self.assertIn('issue: 10', destination.read_text())

    def test_modified_move_is_validated(self):
        destination = self.root / 'moved.md'
        self.old.rename(destination)
        destination.write_text(destination.read_text() + 'updated\n')
        self.commit()
        self.assertEqual(['moved.md'], self.paths())

    def test_pure_move_mixed_with_new_and_modified_records(self):
        self.old.rename(self.root / 'moved.md')
        (self.root / 'new.md').write_text('issue: 14\n')
        (self.root / 'CLAUDE.md').write_text('new rule\n')
        self.commit()
        self.assertEqual(['CLAUDE.md', 'new.md'], self.paths())

    def test_deleted_document_not_validated(self):
        self.old.unlink()
        self.commit()
        self.assertEqual([], self.paths())

class GradleRetryTest(unittest.TestCase):
    def execute(self, mode):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            script = root / '.github/scripts/ci/gradle-with-retry.sh'  # 스크립트 위치 기준으로 루트를 계산한다
            script.parent.mkdir(parents=True)
            shutil.copy(ROOT / '.github/scripts/ci/gradle-with-retry.sh', script)
            (root / 'gradlew').write_text('''#!/bin/bash
count=$(cat count 2>/dev/null || echo 0)
count=$((count + 1))
echo "$count" >count
case "$MODE" in
  success) exit 0 ;;
  transient) if ((count > 1)); then exit 0; fi ;;
esac
echo 'FAILURE: Build failed with an exception.'
if [[ "$MODE" == compilation ]]; then
  echo 'Compilation failed'
else
  echo 'Could not GET https://repo.maven.apache.org/artifact.jar: status code 429'
fi
exit 7
''')
            (root / 'gradlew').chmod(0o700)
            (root / 'sleep').write_text('#!/bin/bash\nexit 0\n')
            (root / 'sleep').chmod(0o700)
            result = subprocess.run(['bash', str(script), 'build'],
                                    cwd=root, capture_output=True, text=True,
                                    env=dict(os.environ, PATH=f'{root}:{os.environ["PATH"]}', MODE=mode))
            return result.returncode, int((root / 'count').read_text())

    def test_success_no_retry(self):
        self.assertEqual((0, 1), self.execute('success'))

    def test_compilation_no_retry(self):
        self.assertEqual((7, 1), self.execute('compilation'))

    def test_429_recovers(self):
        self.assertEqual((0, 2), self.execute('transient'))

    def test_429_bounded(self):
        self.assertEqual((7, 3), self.execute('rate-limit'))

class RuntimeTest(unittest.TestCase):
    def valid(self):
        return {'frameyMessaging': {
            'publisherConfirmType': 'correlated', 'publisherReturns': True, 'mandatory': True,
            'confirmTimeoutMillis': 5000, 'publishLeaseMillis': 30000,
            'schedulingEnabled': True,
            'executor': {'corePoolSize': 2, 'maxPoolSize': 4, 'queueCapacity': 100,
                         'awaitTerminationMillis': 30000},
            'relay': {'initialDelayMillis': 10000, 'fixedDelayMillis': 5000, 'batchSize': 100},
            'cleanup': {'initialDelayMillis': 60000, 'fixedDelayMillis': 3600000,
                        'batchSize': 500, 'retentionMillis': 604800000, 'maxBatches': 10}}}

    def test_valid_settings(self):
        runtime.verify(self.valid())

    def test_unsafe_lease_rejected(self):
        data = self.valid()
        data['frameyMessaging']['publishLeaseMillis'] = 1000
        with self.assertRaises(ValueError):
            runtime.verify(data)

    def test_disabled_scheduler_rejected(self):
        data = self.valid()
        data['frameyMessaging']['schedulingEnabled'] = False
        with self.assertRaises(ValueError):
            runtime.verify(data)

class SnapshotTest(unittest.TestCase):
    TARGET = 'a' * 40
    IMAGE = 'sha256:' + 'b' * 64

    def compose_config(self):
        services = {name: {'container_name': container, 'image': f'{name}:dev'}
                    for name, container in snapshot.EXPECTED_SERVICES.items()}
        services['member-dev'].update({'build': {'context': '.'}, 'environment': {'PASSWORD': 'new'}})
        services['nginx']['volumes'] = [{'target': snapshot.NGINX_CONFIG_PATH, 'source': '/new.conf'}]
        return {'name': 'framey-dev', 'services': services}

    def docker(self, *args):
        if args[:1] == ('compose',) and 'json' in args:
            return subprocess.CompletedProcess(args, 0, stdout=json.dumps(self.compose_config()), stderr='')
        if args[:2] == ('container', 'inspect'):
            inspected = [{'Image': self.IMAGE, 'State': {'Running': True}, 'Config': {'Env': ['PASSWORD=old$secret']}}]
            return subprocess.CompletedProcess(args, 0, stdout=json.dumps(inspected), stderr='')
        if args[:2] == ('image', 'inspect'):
            return subprocess.CompletedProcess(args, 1, stdout='', stderr='No such image')
        return subprocess.CompletedProcess(args, 0, stdout='', stderr='')

    def test_snapshot_pins_actual_image_and_escapes_secrets(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            staged = root / 'previous-default.conf'
            staged.write_text('previous nginx config')
            destination = root / '.git/framey-dev-rollbacks' / f'{self.TARGET}-20261220T000000-1'
            with patch.object(snapshot, 'docker', side_effect=self.docker) as command:
                snapshot.snapshot('compose.yml', str(destination), self.TARGET, str(staged), 'previous')
            saved = json.loads((destination / 'compose.json').read_text())['services']['member-dev']
            tag = f'framey-rollback/member-dev:{destination.name}'
            self.assertEqual({'PASSWORD': 'old$$secret'}, saved['environment'])
            self.assertNotIn('build', saved)
            self.assertEqual('never', saved['pull_policy'])
            self.assertEqual(tag, saved['image'])
            self.assertEqual(0o600, (destination / 'compose.json').stat().st_mode & 0o777)
            self.assertTrue(json.loads((destination / 'manifest.json').read_text())['complete'])
            command.assert_any_call('image', 'tag', self.IMAGE, tag)

    def test_rollback_requires_schema_approval_before_docker(self):
        result = subprocess.run(['bash', str(ROOT / 'framey-infrastructure/scripts/rollback/rollback-dev.sh'), '/invalid'],
                                capture_output=True, text=True,
                                env=dict(os.environ, ROLLBACK_SCHEMA_COMPATIBLE='false'))
        self.assertNotEqual(0, result.returncode)
        self.assertIn('ROLLBACK_SCHEMA_COMPATIBLE=true', result.stderr)

class BadgeTest(unittest.TestCase):
    SHA = 'c' * 40

    def execute(self, body, result):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            pull = {'state': 'open', 'head': {'sha': self.SHA}, 'base': {'sha': self.SHA}, 'body': body}
            (root / 'pull.json').write_text(json.dumps(pull))
            (root / 'gh').write_text('''#!/bin/bash
if [[ "$*" == *PATCH* ]]; then cat >"$FIXTURE/patched.json"; else cat "$FIXTURE/pull.json"; fi
''')
            (root / 'gh').chmod(0o700)
            process = subprocess.run([sys.executable, '-I', str(ROOT / '.github/scripts/ai/compound/update-compound-badge.py')],
                                     capture_output=True, text=True,
                                     env=dict(os.environ, PATH=f'{root}:{os.environ["PATH"]}', FIXTURE=str(root),
                                              GH_TOKEN='fixture', REPO='test/repo', PR_NUMBER='1',
                                              HEAD_SHA=self.SHA, BASE_SHA=self.SHA, RESULT=result))
            self.assertEqual(0, process.returncode, process.stderr)
            path = root / 'patched.json'
            return json.loads(path.read_text())['body'] if path.exists() else body

    def test_badge_added_before_coderabbit_and_idempotent(self):
        body = 'Description\n\n## CodeRabbit Summary\nDetails'
        updated = self.execute(body, 'pass')
        self.assertLess(updated.index('compound-engineering-badge:start'), updated.index('## CodeRabbit'))
        self.assertEqual(updated, self.execute(updated, 'pass'))

    def test_failed_verification_removes_only_badge(self):
        original = 'Description\n\n## CodeRabbit Summary\nDetails'
        updated = self.execute(original, 'pass')
        removed = self.execute(updated, 'fail')
        self.assertNotIn('compound-engineering-badge:start', removed)
        self.assertIn('Description', removed)
        self.assertIn('## CodeRabbit Summary\nDetails', removed)

if __name__ == '__main__':
    unittest.main()
