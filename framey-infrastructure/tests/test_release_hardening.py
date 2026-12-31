import base64
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]


def load(name, relative):
    spec = importlib.util.spec_from_file_location(name, ROOT / relative)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


rulesets = load('rulesets', '.github/scripts/repository/verify-rulesets.py')
notify = load('notify', '.github/scripts/cd/notify-deploy.py')
sha_images = load('sha_images', 'framey-infrastructure/scripts/maintenance/prune-sha-images.py')


class RulesetVerificationTest(unittest.TestCase):
    def test_missing_required_check_fails(self):
        self.assertEqual(['CI Required'], rulesets.verify([], ['CI Required']))

    def test_other_checks_do_not_satisfy_ci_required(self):
        rules = [{'type': 'required_status_checks', 'parameters': {
            'required_status_checks': [{'context': 'build'}]}}]
        self.assertEqual(['CI Required'], rulesets.verify(rules, ['CI Required']))

    def test_effective_required_check_passes(self):
        rules = [{'type': 'required_status_checks', 'parameters': {
            'required_status_checks': [{'context': 'CI Required', 'integration_id': 15368}]}}]
        self.assertEqual([], rulesets.verify(rules, ['CI Required']))

    def test_paginated_input_and_missing_branch_rules(self):
        script = ROOT / '.github/scripts/repository/verify-rulesets.py'
        for data, expected in [([[]], 1), ([[{'type': 'required_status_checks', 'parameters': {
            'required_status_checks': [{'context': 'CI Required'}]}}]], 0)]:
            result = subprocess.run(['python3', str(script), '--branch', 'dev'],
                                    input=json.dumps(data), text=True, capture_output=True)
            self.assertEqual(expected, result.returncode, result.stderr)


class BasicAuthTest(unittest.TestCase):
    def test_credentials_are_passed_via_stdin_not_process_arguments(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            curl = root / 'curl'
            curl.write_text('#!/bin/bash\nprintf "%s\\n" "$@" >"$FIXTURE/args"\ncat >"$FIXTURE/config"\n')
            curl.chmod(0o700)
            helper = ROOT / 'framey-infrastructure/scripts/lib/https-auth.sh'
            env = dict(os.environ, PATH=f'{root}:{os.environ["PATH"]}', FIXTURE=directory,
                       DEV_HTTP_USER='tester', DEV_HTTP_PASSWORD='secret$with"quotes')
            result = subprocess.run(['bash', '-c', 'source "$1"; framey_curl https://example.invalid',
                                     'test', str(helper)], env=env, capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertNotIn(env['DEV_HTTP_PASSWORD'], (root / 'args').read_text())
            encoded = base64.b64encode(b'tester:secret$with"quotes').decode()
            self.assertIn('Authorization: Basic ' + encoded, (root / 'config').read_text())

    def test_missing_credentials_fail_before_request(self):
        helper = ROOT / 'framey-infrastructure/scripts/lib/https-auth.sh'
        env = dict(os.environ, DEV_HTTP_USER='', DEV_HTTP_PASSWORD='')
        result = subprocess.run(['bash', '-c', 'source "$1"; framey_curl https://example.invalid',
                                 'test', str(helper)], env=env, text=True, capture_output=True)
        self.assertNotEqual(0, result.returncode)
        self.assertIn('DEV_HTTP_USER', result.stderr)

    def test_nginx_basic_auth_is_disabled_only_for_health_and_authenticated_api(self):
        source = (ROOT / 'framey-infrastructure/nginx/default.conf').read_text()
        https = source.split('listen 443 ssl;', 1)[1]
        self.assertIn('auth_basic "FRAMEY DEV";', https)
        self.assertIn('auth_basic_user_file /etc/nginx/dev.htpasswd;', https)
        unprotected = re.findall(r'location (?:=|\^~) (\S+) \{\s+auth_basic off;', https)
        self.assertEqual(
            ['/health'] + [f'/api/v1/{name}{suffix}'
                           for name in ('members', 'visitor', 'collages', 'archives') for suffix in ('', '/')],
            unprotected)
        self.assertEqual(len(unprotected), https.count('auth_basic off;'))
        self.assertRegex(https, r'location \^~ /api/v1/visitor/internal/ \{\s+return 404;\s+\}')


class ReleaseConfigurationTest(unittest.TestCase):
    def test_all_base_images_are_digest_pinned(self):
        dockerfiles = list((ROOT / 'framey-application').glob('*/Dockerfile'))
        dockerfiles.append(ROOT / 'framey-infrastructure/swagger-dev/Dockerfile')
        for path in dockerfiles:
            for image in re.findall(r'^FROM (\S+)', path.read_text(), re.M):
                self.assertRegex(image, r'@sha256:[0-9a-f]{64}$', str(path))


class ShaImageRetentionTest(unittest.TestCase):
    def test_manual_cleanup_acquires_repository_lock_file(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / '.git/framey-dev-rollbacks'
            root.mkdir(parents=True)
            argv = ['prune-sha-images.py', '--root', str(root), '--target', 'a' * 40, '--dry-run']
            with patch('sys.argv', argv), patch.object(sha_images, 'output', return_value='') as command:
                self.assertEqual(0, sha_images.main())
                command.assert_any_call('image', 'ls', '--no-trunc', '--format', '{{.Repository}}:{{.Tag}} {{.ID}}')
            self.assertTrue((root.parent / 'framey-dev.lock').is_file())

    def test_only_unprotected_old_sha_tags_are_removed(self):
        current, old = 'a' * 40, 'b' * 40
        images = '\n'.join([
            f'framey-member:{current} sha256:{"1" * 64}',
            f'framey-member:{old} sha256:{"2" * 64}',
            f'framey-archive:{old} sha256:{"3" * 64}',
            f'framey-member:dev sha256:{"4" * 64}',
            f'other:{old} sha256:{"5" * 64}',
        ])
        self.assertEqual([f'framey-archive:{old}'],
                         sha_images.candidates(images, {'sha256:' + '2' * 64}, current))


class DeploymentNotificationTest(unittest.TestCase):
    def environment(self, ci='success', deploy='success'):
        return dict(CI_RESULT=ci, DEPLOY_RESULT=deploy, GITHUB_REPOSITORY='test/repo',
                    GITHUB_SHA='a' * 40, GITHUB_SERVER_URL='https://github.com', GITHUB_RUN_ID='1')

    def test_ci_failure_is_reported_as_blocked(self):
        data = notify.payload(self.environment('failure', 'skipped'))
        self.assertIn('**blocked**', data['content'])
        self.assertEqual({'parse': []}, data['allowed_mentions'])

    def test_deploy_failure_is_not_reported_as_success(self):
        self.assertIn('**failure**', notify.payload(self.environment(deploy='failure'))['content'])

    def test_missing_webhook_is_nonfatal(self):
        with patch.dict(os.environ, self.environment(), clear=True):
            self.assertEqual(0, notify.main())

    def test_invalid_webhook_is_rejected_without_request(self):
        env = self.environment() | {'DISCORD_DEPLOY_WEBHOOK_URL': 'https://example.invalid/api/webhooks/token'}
        with patch.dict(os.environ, env, clear=True), patch.object(notify.urllib.request, 'urlopen') as request:
            self.assertEqual(1, notify.main())
            request.assert_not_called()


if __name__ == '__main__':
    unittest.main()
