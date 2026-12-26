import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]

class DeployWorkflowTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        scripts = self.root / 'framey-infrastructure/scripts'
        shutil.copytree(ROOT / 'framey-infrastructure/scripts', scripts)
        self.git('init', '-q')
        self.git('config', 'user.email', 'test@example.invalid')
        self.git('config', 'user.name', 'test')
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')
        self.target = self.git('rev-parse', 'HEAD')
        self.binary = self.root / 'bin'
        self.binary.mkdir()
        (self.root / 'dev.htpasswd').write_text('tester:fixture-hash\n')
        (self.binary / 'sleep').write_text('#!/bin/bash\nexit 0\n')
        (self.binary / 'flock').write_text('#!/bin/bash\nexit 0\n')
        (self.binary / 'docker').write_text('''#!/usr/bin/env python3
import json
import os
from pathlib import Path
import sys
root = Path(os.environ['FRAMEY_ROOT'])
args = sys.argv[1:]
with (root / 'calls').open('a') as log:
    log.write(json.dumps(args) + '\\n')
services = {f'{app}-dev': {'container_name': f'framey-dev-{app}', 'image': f'framey-{app}:dev'}
            for app in ('member', 'collage', 'archive')}
services.update({'swagger-dev': {'container_name': 'framey-dev-swagger', 'image': 'swagger'},
                 'nginx': {'container_name': 'framey-dev-nginx', 'image': 'nginx',
                           'volumes': [{'target': '/etc/nginx/conf.d/default.conf', 'source': '/new.conf'}]}})
if args[0] == 'container' and args[1:2] == ['inspect']:
    args = args[1:]
if args[0] == 'inspect':
    if '-f' in args:
        print('healthy' if 'Health.Status' in args[args.index('-f') + 1] else 'true')
    elif '--format' in args:
        print('status=running exit=0 oom=false restarts=0 health=healthy')
    else:
        print(json.dumps([{'Image': 'sha256:' + 'a' * 64, 'State': {'Running': True},
                           'Config': {'Env': ['SECRET=old$value']}}]))
elif args[0] == 'image' and args[1] == 'inspect':
    tags = (root / 'tags')
    if args[-1] in (tags.read_text().split() if tags.exists() else []):
        print('sha256:' + 'a' * 64)
    else:
        print('No such image', file=sys.stderr)
        sys.exit(1)
elif args[0] == 'image' and args[1] == 'tag':
    with (root / 'tags').open('a') as tags:
        tags.write(args[3] + '\\n')
elif args[0] == 'logs':
    access_log = root / 'nginx-access.log'
    if args[-1] == 'framey-dev-nginx' and access_log.exists() and os.environ.get('NO_ACCESS_LOG') != 'true':
        print(access_log.read_text())
elif args[0] == 'cp':
    Path(args[-1]).write_text('old nginx config')
elif args[0] == 'compose':
    if '--format' in args:
        print(json.dumps({'name': 'framey-dev', 'services': services}))
    if 'up' in args and 'framey-dev-rollbacks' in ' '.join(args):
        (root / 'rolled-back').touch()
        if os.environ.get('FAIL_ROLLBACK') == 'true':
            sys.exit(8)
elif args[0] == 'exec' and 'wget' in args:
    if args[-1].endswith('/actuator/health'):
        failed = (os.environ.get('FAIL_HEALTH') == 'true' and args[1] == 'framey-dev-member'
                  and not (root / 'rolled-back').exists())
        print(json.dumps({'groups': ['liveness', 'readiness'], 'status': 'DOWN' if failed else 'UP'}))
    elif args[-1].endswith('/actuator/info'):
        print(os.environ['INFO'])
''')
        (self.binary / 'curl').write_text('''#!/usr/bin/env python3
from pathlib import Path
import sys
import os
args = sys.argv[1:]
if '--write-out' in args:
    print('200' if os.environ.get('AUTH_BYPASS') == 'true' else '401', end='')
    sys.exit(0)
if '-D' in args:
    trace = args[args.index('-H') + 1]
    Path(args[args.index('-D') + 1]).write_text(trace + '\\r\\n')
    path = args[-1].split('dev-swagger.framey.kr')[1]
    with (Path(os.environ['FRAMEY_ROOT']) / 'nginx-access.log').open('a') as log:
        log.write('1.1.1.1 [x] "GET ' + path + ' HTTP/2.0" status=200 bytes=1 traceId='
                  + trace.split(': ', 1)[1] + ' requestTime=0.001 upstreamTime=0.001\\n')
print('{"openapi":"3.1.0","paths":{},"servers":[{"url":"/"}]}')
''')
        for binary in self.binary.iterdir():
            binary.chmod(0o700)
        self.info = {'frameyMessaging': {
            'publisherConfirmType': 'correlated', 'publisherReturns': True, 'mandatory': True,
            'confirmTimeoutMillis': 5000, 'publishLeaseMillis': 30000, 'schedulingEnabled': True,
            'executor': {'corePoolSize': 2, 'maxPoolSize': 4, 'queueCapacity': 100, 'awaitTerminationMillis': 30000},
            'relay': {'initialDelayMillis': 10000, 'fixedDelayMillis': 5000, 'batchSize': 100},
            'cleanup': {'initialDelayMillis': 60000, 'fixedDelayMillis': 3600000,
                        'retentionMillis': 604800000, 'batchSize': 500, 'maxBatches': 10}}}

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def calls(self):
        path = self.root / 'calls'
        return [json.loads(line) for line in path.read_text().splitlines()] if path.exists() else []

    def deploy(self, **extra):
        return subprocess.run(['bash', str(self.root / 'framey-infrastructure/scripts/deployment/deploy-dev.sh'), self.target],
                              env=dict(os.environ, FRAMEY_ROOT=str(self.root), TMPDIR=str(self.root), INFO=json.dumps(self.info),
                                       PATH=f'{self.binary}:{os.environ["PATH"]}', DEV_HTTP_USER='tester', DEV_HTTP_PASSWORD='fixture', DEV_AUTH_FILE=str(self.root / 'dev.htpasswd'),
                                       DEV_DB_URL='test', DEV_DB_USER='test',
                                       DEV_DB_PASSWORD='secret', DEV_RABBITMQ_HOST='rabbitmq', DEV_RABBITMQ_PORT='5672',
                                       DEV_RABBITMQ_USER='test', DEV_RABBITMQ_PASSWORD='secret',
                                       DEV_REDIS_PASSWORD='secret', DEV_INTERNAL_API_SECRET='test-internal',
                                       DEV_JWT_PUBLIC_KEY='public', DEV_JWT_PRIVATE_KEY='private',
                                       DEV_S3_BUCKET='framey-dev-test', DEV_S3_REGION='ap-northeast-2', AUTO_ROLLBACK='false') | extra,
                              capture_output=True, text=True)

    def deploy_over_previous(self, **extra):
        (self.root / '.git/framey-dev-success').write_text(self.target + '\n')
        previous = self.root / 'previous-compose.yml'
        previous.write_text('name: previous\n')
        staged = self.root / 'staged-default.conf'
        staged.write_text('nginx before checkout')
        return self.deploy(FORCE_FULL='true', PREVIOUS_DEPLOYMENT_SHA=self.target, PREVIOUS_COMPOSE=str(previous),
                           PREVIOUS_NGINX_CONF=str(staged), **extra)

    def output(self, result):
        return result.stdout + result.stderr

    def test_missing_internal_api_secret_stops_deployment(self):
        result = self.deploy(DEV_INTERNAL_API_SECRET='')
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('DEV_INTERNAL_API_SECRET', self.output(result))

    def test_missing_s3_settings_stop_deployment(self):
        for name in ('DEV_S3_BUCKET', 'DEV_S3_REGION'):
            with self.subTest(name=name):
                result = self.deploy(**{name: ''})
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(name, self.output(result))

    def test_success_records_sha_only_after_all_verification(self):
        result = self.deploy()
        self.assertEqual(0, result.returncode, self.output(result))
        self.assertEqual(self.target, (self.root / '.git/framey-dev-success').read_text().strip())
        self.assertIn('메시징 실행 설정 검증이 완료되었습니다', result.stdout)
        self.assertIn('archive 요청/응답 TraceId 전달 정상', result.stdout)
        self.assertIn('archive Nginx access log TraceId 출력 확인', result.stdout)
        results = list((self.root / '.git/framey-dev-logs').glob('*/result'))
        self.assertEqual(['success'], [path.read_text().strip() for path in results])

    def test_unauthenticated_access_blocks_deploy_success(self):
        result = self.deploy(AUTH_BYPASS='true')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('Unauthenticated access was not denied', self.output(result))
        self.assertFalse((self.root / '.git/framey-dev-success').exists())

    def test_missing_auth_file_fails_before_container_changes(self):
        result = self.deploy(DEV_AUTH_FILE=str(self.root / 'missing.htpasswd'))
        self.assertNotEqual(0, result.returncode)
        self.assertIn('Basic Auth 파일', self.output(result))
        self.assertFalse([call for call in self.calls() if call[0] == 'compose' and 'up' in call])

    def test_dispatcher_version_mismatch_is_reported_but_not_blocking(self):
        result = self.deploy(FRAMEY_DISPATCHER_SHA256='0' * 64)
        self.assertEqual(0, result.returncode, self.output(result))
        self.assertIn('서버 Dispatcher와 저장소 버전이 일치하지 않습니다', result.stderr)
        self.assertIn('/opt/framey/bin/', result.stdout)

    def test_strict_dispatcher_version_blocks_before_container_changes(self):
        result = self.deploy(FRAMEY_DISPATCHER_SHA256='0' * 64, DISPATCHER_VERSION_STRICT='true')
        self.assertNotEqual(0, result.returncode)
        self.assertFalse([call for call in self.calls() if call[0] == 'compose' and 'up' in call])
        self.assertFalse((self.root / '.git/framey-dev-success').exists())

    def test_missing_nginx_access_log_trace_blocks_success(self):
        result = self.deploy(NO_ACCESS_LOG='true')
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / '.git/framey-dev-success').exists())
        self.assertIn('Nginx access log에서 traceId=', self.output(result))
        results = list((self.root / '.git/framey-dev-logs').glob('*/result'))
        self.assertEqual(['failed'], [path.read_text().strip() for path in results])

    def test_snapshot_is_created_from_previous_compose_and_nginx_config(self):
        result = self.deploy_over_previous()
        self.assertEqual(0, result.returncode, self.output(result))
        snapshot = next((self.root / '.git/framey-dev-rollbacks').iterdir())
        manifest = json.loads((snapshot / 'manifest.json').read_text())
        self.assertEqual('previous', manifest['composeSource'])
        self.assertTrue(manifest['complete'])
        self.assertEqual('nginx before checkout', (snapshot / 'default.conf').read_text())

    def test_snapshot_is_skipped_without_trusted_previous_state(self):
        result = self.deploy()
        self.assertEqual(0, result.returncode, self.output(result))
        self.assertIn('신뢰할 수 있는 이전 실행 설정이 없어 스냅샷 생성을 생략합니다', result.stderr)
        self.assertFalse((self.root / '.git/framey-dev-rollbacks').exists())

    def test_script_only_changes_do_not_rebuild_containers(self):
        (self.root / '.git/framey-dev-success').write_text(self.target + '\n')
        script = self.root / 'framey-infrastructure/scripts/deployment/deploy-dev.sh'
        script.write_text(script.read_text() + '\n# change\n')
        self.git('add', str(script))
        self.git('commit', '-qm', 'script only')
        self.target = self.git('rev-parse', 'HEAD')
        result = self.deploy()
        self.assertEqual(0, result.returncode, self.output(result))
        self.assertIn('컨테이너 배포가 필요한 변경 사항이 없습니다', result.stdout)
        self.assertEqual([], [call for call in self.calls() if call[:2] == ['compose', '-f'] and 'build' in call])

    def test_failed_health_keeps_success_sha_unchanged(self):
        state = self.root / '.git/framey-dev-success'
        state.write_text(self.target + '\n')
        result = self.deploy(FAIL_HEALTH='true', FORCE_FULL='true')
        self.assertNotEqual(0, result.returncode)
        self.assertEqual(self.target, state.read_text().strip())
        self.assertIn('실패 대상: framey-dev-member', result.stderr)
        self.assertIn('status=running exit=0 oom=false', result.stderr)
        calls = [json.loads(line) for line in (self.root / 'calls').read_text().splitlines()]
        logs = [call[-1] for call in calls if call[0] == 'logs']
        self.assertEqual(['framey-dev-member'], logs)

    def test_invalid_runtime_settings_block_success(self):
        self.info['frameyMessaging']['schedulingEnabled'] = False
        result = self.deploy()
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / '.git/framey-dev-success').exists())
        self.assertIn('Outbox scheduling must be enabled', self.output(result))

    def test_approved_rollback_restores_but_original_deploy_fails(self):
        result = self.deploy_over_previous(FAIL_HEALTH='true', AUTO_ROLLBACK='true', ROLLBACK_SCHEMA_COMPATIBLE='true')
        self.assertNotEqual(0, result.returncode)
        self.assertTrue((self.root / 'rolled-back').exists(), self.output(result))
        self.assertTrue((self.root / '.git/framey-dev-rollback-pending').exists())
        self.assertIn('Rollback successfully verified', result.stdout)

    def test_rollback_failure_keeps_pending_marker(self):
        result = self.deploy_over_previous(FAIL_HEALTH='true', AUTO_ROLLBACK='true',
                                           ROLLBACK_SCHEMA_COMPATIBLE='true', FAIL_ROLLBACK='true')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('롤백 실패', result.stderr)
        self.assertTrue((self.root / '.git/framey-dev-rollback-pending').exists())

    def test_auto_rollback_without_schema_approval_does_not_run(self):
        result = self.deploy_over_previous(FAIL_HEALTH='true', AUTO_ROLLBACK='true', ROLLBACK_SCHEMA_COMPATIBLE='false')
        self.assertNotEqual(0, result.returncode)
        self.assertFalse((self.root / 'rolled-back').exists())
        self.assertIn('자동 롤백 생략', result.stderr)

    def test_pending_marker_forces_redeploy_and_is_cleared_on_success(self):
        (self.root / '.git/framey-dev-success').write_text(self.target + '\n')
        marker = self.root / '.git/framey-dev-rollback-pending'
        marker.write_text('previous rollback')
        result = self.deploy()
        self.assertEqual(0, result.returncode, self.output(result))
        self.assertFalse(marker.exists())
        self.assertIn('전체 배포 필요 상태 확인', result.stdout)

if __name__ == '__main__':
    unittest.main()
