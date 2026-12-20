import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = ROOT / 'framey-infrastructure/scripts'
DAY = 86400

def load(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

deploy_logs = load('deploy_logs', 'framey-infrastructure/scripts/maintenance/prune-deploy-logs.py')

class ScriptKindTest(unittest.TestCase):
    """파일 확장자와 shebang이 일치해야 한다 (다른 스크립트 내용으로 덮어쓰인 사고 방지)."""

    def scripts(self):
        for base in ('.github/scripts', 'framey-infrastructure/scripts'):
            for path in sorted((ROOT / base).rglob('*')):
                if path.is_file() and path.suffix in ('.sh', '.py') and '__pycache__' not in path.parts:
                    yield path

    def test_shebang_matches_extension(self):
        for path in self.scripts():
            first = path.read_text(encoding='utf-8').splitlines()[0]
            expected = 'bash' if path.suffix == '.sh' else 'python3'
            if path.name == 'deployment-lock.sh':
                continue  # source 전용 라이브러리
            self.assertTrue(first.startswith('#!') and expected in first, f'{path.relative_to(ROOT)}: {first}')

class DeploymentLockTest(unittest.TestCase):
    """dispatcher가 잡은 Lock은 fd 9로 상속되고, 실제 점유 여부까지 확인해야 재사용된다."""

    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.lock = Path(self.directory.name) / 'framey-dev.lock'
        self.lock.write_text('')

    def check(self, setup):
        code = f'''
import fcntl, os, subprocess, sys
lock = {str(self.lock)!r}
other = {str(Path(self.directory.name) / "other")!r}
{setup}
sys.exit(subprocess.run([sys.executable, {str(SCRIPTS / 'lib/deployment_lock.py')!r}, 'check', lock],
                        pass_fds=(9,) if os.path.exists('/dev/fd/9') else ()).returncode)
'''
        return subprocess.run([sys.executable, '-c', code]).returncode

    def test_inherited_and_held_lock_is_reused(self):
        self.assertEqual(0, self.check('fd = os.open(lock, os.O_RDWR); os.dup2(fd, 9); fcntl.flock(9, fcntl.LOCK_EX)'))

    def test_inherited_but_not_held_lock_is_not_trusted(self):
        # 환경변수·fd 선언만으로는 재사용하지 못한다. 실제로 점유하지 않은 Lock은 새로 획득해야 한다.
        self.assertEqual(1, self.check('fd = os.open(lock, os.O_RDWR); os.dup2(fd, 9)'))

    def test_missing_fd_is_not_trusted(self):
        self.assertEqual(1, self.check('pass'))

    def test_fd_for_another_file_is_not_trusted(self):
        self.assertEqual(1, self.check(
            'fd = os.open(other, os.O_RDWR | os.O_CREAT); os.dup2(fd, 9); fcntl.flock(9, fcntl.LOCK_EX)'))

class FakeDocker:
    """framey-rollback/* 태그 상태를 파일로 유지하는 docker 스텁."""

    SCRIPT = '''#!/usr/bin/env python3
import json, os, sys
from pathlib import Path
state = Path(os.environ['FAKE_DOCKER_STATE'])
tags = json.loads(state.read_text())
args = sys.argv[1:]
if args[:2] == ['image', 'ls']:
    print('\\n'.join(tags))
elif args[:2] == ['image', 'rm']:
    tag = args[2]
    if os.environ.get('FAIL_RM') and os.environ['FAIL_RM'] in tag:
        print('Error: conflict: unable to delete', file=sys.stderr)
        sys.exit(1)
    if tag not in tags:
        print('Error response from daemon: No such image: ' + tag, file=sys.stderr)
        sys.exit(1)
    tags.remove(tag)
    state.write_text(json.dumps(tags))
'''

    def __init__(self, directory):
        self.bin = directory / 'bin'
        self.bin.mkdir()
        (self.bin / 'docker').write_text(self.SCRIPT)
        (self.bin / 'docker').chmod(0o700)
        self.state = directory / 'tags.json'
        self.state.write_text('[]')

    def tags(self):
        return json.loads(self.state.read_text())

    def add(self, *tags):
        self.state.write_text(json.dumps(self.tags() + list(tags)))

    def env(self, **extra):
        return dict(os.environ, PATH=f'{self.bin}:{os.environ["PATH"]}', FAKE_DOCKER_STATE=str(self.state), **extra)

class PruneRollbacksTest(unittest.TestCase):
    SERVICES = ('member-dev', 'nginx')

    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        (self.root / '.git').mkdir()
        self.base = self.root / '.git/framey-dev-rollbacks'
        self.base.mkdir()
        self.docker = FakeDocker(self.root)
        self.counter = 0

    def snapshot(self, age_days, manifest=True):
        self.counter += 1
        name = f'{self.counter:040x}-20261201T00000{self.counter}-{self.counter}'
        path = self.base / name
        path.mkdir()
        tags = [f'framey-rollback/{service}:{name}' for service in self.SERVICES]
        if manifest:
            (path / 'manifest.json').write_text(json.dumps({'images': {
                service: {'tag': f'framey-rollback/{service}:{name}', 'image_id': 'sha256:x'} for service in self.SERVICES}}))
        (path / 'compose.json').write_text('{}')
        os.utime(path, (time.time() - age_days * DAY, time.time() - age_days * DAY))
        self.docker.add(*tags)
        return name

    def prune(self, *args, **env):
        return subprocess.run([sys.executable, str(SCRIPTS / 'maintenance/prune-dev-rollbacks.py'),
                               '--root', str(self.base), *args],
                              capture_output=True, text=True, env=self.docker.env(**env))

    def names(self):
        return sorted(path.name for path in self.base.iterdir())

    def test_old_snapshots_are_removed_with_images_and_newest_are_kept(self):
        snapshots = [self.snapshot(age) for age in (5, 4, 3, 2, 1)]
        result = self.prune('--keep', '3')
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertEqual(sorted(snapshots[2:]), self.names())
        self.assertEqual(6, len(self.docker.tags()))
        self.assertFalse([tag for tag in self.docker.tags() if snapshots[0] in tag or snapshots[1] in tag])

    def test_pending_rollback_snapshot_is_protected(self):
        oldest = self.snapshot(9)
        for age in (3, 2, 1):
            self.snapshot(age)
        (self.root / '.git/framey-dev-rollback-pending').write_text(str(self.base / oldest) + '\n')
        result = self.prune('--keep', '2')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(oldest, self.names())
        self.assertTrue([tag for tag in self.docker.tags() if oldest in tag])

    def test_failed_image_removal_keeps_unusable_tombstone_and_retries(self):
        doomed = self.snapshot(9)
        for age in (3, 2):
            self.snapshot(age)
        failed = self.prune('--keep', '2', FAIL_RM='nginx')
        self.assertEqual(1, failed.returncode)
        # 디렉터리가 일부 삭제된 상태로 롤백 대상에 남지 않는다: 점으로 시작하는 tombstone이다.
        self.assertNotIn(doomed, self.names())
        self.assertIn('.pruning-' + doomed, self.names())
        retry = self.prune('--keep', '2')
        self.assertEqual(0, retry.returncode, retry.stderr)
        self.assertNotIn('.pruning-' + doomed, self.names())
        self.assertFalse([tag for tag in self.docker.tags() if doomed in tag])

    def test_interrupted_prune_without_manifest_is_resumed_from_docker_tags(self):
        doomed = self.snapshot(9, manifest=False)
        (self.base / doomed).rename(self.base / ('.pruning-' + doomed))
        for age in (3, 2):
            self.snapshot(age)
        result = self.prune('--keep', '2')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertNotIn('.pruning-' + doomed, self.names())
        self.assertFalse([tag for tag in self.docker.tags() if doomed in tag])

    def test_orphan_image_tags_without_directory_are_removed(self):
        keep = [self.snapshot(2), self.snapshot(1)]
        orphan = 'f' * 40 + '-20261101T000000-9'
        self.docker.add(f'framey-rollback/member-dev:{orphan}')
        result = self.prune('--keep', '2')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(sorted(keep), self.names())
        self.assertFalse([tag for tag in self.docker.tags() if orphan in tag])

    def test_unrelated_directories_and_minimum_keep_are_respected(self):
        (self.base / 'manual-notes').mkdir()
        self.snapshot(2)
        self.assertEqual(2, self.prune('--keep', '1').returncode)
        self.assertIn('manual-notes', self.names())
        self.assertEqual(0, self.prune('--keep', '2').returncode)
        self.assertIn('manual-notes', self.names())

class PruneDeployLogsTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.ids = {}

    def log(self, name, kind, age_days):
        self.ids[name] = f'20261220T0000{len(self.ids):02d}Z-{len(self.ids):012x}-1'
        path = self.root / self.ids[name]
        path.mkdir()
        if kind:
            (path / 'result').write_text(kind)
        (path / 'build.log').write_text('log')
        os.utime(path, (time.time() - age_days * DAY, time.time() - age_days * DAY))

    def prune(self, **overrides):
        values = dict(root=self.root, success_days=7, failure_days=30, max_success=20, max_failure=50,
                      protect=set(), now=time.time())
        values.update(overrides)
        values['protect'] = {self.ids[name] for name in values['protect']}
        return deploy_logs.prune_logs(values['root'], values['success_days'], values['failure_days'],
                                      values['max_success'], values['max_failure'], values['protect'], values['now'])

    def names(self):
        aliases = {identifier: name for name, identifier in self.ids.items()}
        return {aliases.get(path.name, path.name) for path in self.root.iterdir()}

    def test_success_and_failure_have_different_retention(self):
        self.log('success-old', 'success', 8)
        self.log('success-new', 'success', 6)
        self.log('failed-old', 'failed', 31)
        self.log('failed-new', 'failed', 29)
        self.prune()
        self.assertEqual({'success-new', 'failed-new'}, self.names())

    def test_count_limit_keeps_newest(self):
        for index in range(5):
            self.log(f'success-{index}', 'success', index)
        self.prune(max_success=2)
        self.assertEqual({'success-0', 'success-1'}, self.names())

    def test_unfinished_logs_are_kept_for_a_day_then_treated_as_failed(self):
        self.log('running', None, 0.5)
        self.log('crashed', None, 2)
        self.log('crashed-old', None, 40)
        self.prune()
        self.assertEqual({'running', 'crashed'}, self.names())

    def test_current_deployment_is_protected(self):
        self.log('current', 'success', 100)
        self.prune(protect={'current'})
        self.assertEqual({'current'}, self.names())

    def test_legacy_tmp_directories_are_cleaned_after_retention(self):
        for name, age in (('framey-deploy.old', 9), ('framey-deploy.new', 1), ('unrelated', 30)):
            path = self.root / name
            path.mkdir()
            os.utime(path, (time.time() - age * DAY, time.time() - age * DAY))
        deploy_logs.prune_legacy(self.root, 7, time.time(), set())
        self.assertEqual({'framey-deploy.new', 'unrelated'}, self.names())

class NginxTraceIdContractTest(unittest.TestCase):
    """Nginx가 허용하는 TraceId 형식·응답 헤더는 TraceIdFilter와 일치해야 한다."""

    def setUp(self):
        self.nginx = (ROOT / 'framey-infrastructure/nginx/default.conf').read_text()
        self.filter = next(ROOT.glob('framey-monitoring/**/TraceIdFilter.java')).read_text()

    def test_nginx_accepts_exactly_the_format_the_application_accepts(self):
        app = re.search(r'Pattern\.compile\("(\^\[[^"]+\$)"\)', self.filter).group(1)
        nginx = re.search(r'"~(\^\[[^"]+\$)"\s+\$http_x_trace_id', self.nginx).group(1)
        self.assertEqual(app, nginx)

    def test_generated_trace_id_is_within_the_accepted_format(self):
        # Nginx 대체값($request_id)은 32자리 hex라 앱 허용 길이(1~64) 안이다.
        self.assertRegex(self.nginx, r'default\s+\$request_id;')

class DispatcherPreviousStateTest(unittest.TestCase):
    """checkout 전에 이전 Compose와 실행 중인 Nginx 설정을 확보해 deploy 스크립트에 넘긴다."""

    COMPOSE = 'framey-infrastructure/docker/dev/docker-compose-dev.yml'
    DEPLOY = 'framey-infrastructure/scripts/deployment/deploy-dev.sh'

    def git(self, cwd, *args):
        return subprocess.check_output(['git', '-C', str(cwd), *args], text=True).strip()

    first_compose_path = COMPOSE

    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        base = Path(self.directory.name)
        origin, seed, self.server = base / 'origin.git', base / 'seed', base / 'server'
        subprocess.check_call(['git', 'init', '-q', '--bare', '-b', 'dev', str(origin)])
        subprocess.check_call(['git', 'clone', '-q', str(origin), str(seed)], stderr=subprocess.DEVNULL)
        self.git(seed, 'config', 'user.email', 'test@example.invalid')
        self.git(seed, 'config', 'user.name', 'test')
        self.git(seed, 'checkout', '-q', '-b', 'dev')
        self.first = self.commit(seed, 'name: previous\n', 'echo first', self.first_compose_path)
        subprocess.check_call(['git', 'clone', '-q', str(origin), str(self.server)], stderr=subprocess.DEVNULL)
        self.git(self.server, 'checkout', '-q', '--detach', self.first)
        (self.server / '.git/framey-dev-success').write_text(self.first + '\n')
        self.second = self.commit(seed, 'name: next\n', '''
cat "$PREVIOUS_COMPOSE" >"$FRAMEY_ROOT/captured-compose"
cat "$PREVIOUS_NGINX_CONF" >"$FRAMEY_ROOT/captured-nginx"
cat "$FRAMEY_ROOT/framey-infrastructure/docker/dev/docker-compose-dev.yml" >"$FRAMEY_ROOT/checked-out-compose"
''')
        self.bin = base / 'bin'
        self.bin.mkdir()
        (self.bin / 'flock').write_text('#!/bin/bash\nexit 0\n')
        (self.bin / 'docker').write_text('''#!/bin/bash
case "$1" in
  container) exit 0 ;;
  cp) printf 'running nginx config' >"$3" ;;
esac
''')
        for stub in self.bin.iterdir():
            stub.chmod(0o700)

    def commit(self, seed, compose, deploy_body, compose_path=COMPOSE):
        for path, content in ((compose_path, compose), (self.DEPLOY, '#!/usr/bin/env bash\n' + deploy_body + '\n')):
            target = seed / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content)
        self.git(seed, 'add', '.')
        self.git(seed, 'commit', '-qm', 'fixture')
        self.git(seed, 'push', '-q', 'origin', 'dev')
        return self.git(seed, 'rev-parse', 'HEAD')

    def test_previous_compose_and_nginx_config_are_captured_before_checkout(self):
        result = subprocess.run(['bash', str(SCRIPTS / 'deployment/deploy-dispatch.sh'), self.second],
                                capture_output=True, text=True,
                                env=dict(os.environ, FRAMEY_ROOT=str(self.server),
                                         PATH=f'{self.bin}:{os.environ["PATH"]}'))
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertEqual('name: previous\n', (self.server / 'captured-compose').read_text())
        self.assertEqual('running nginx config', (self.server / 'captured-nginx').read_text())
        self.assertEqual('name: next\n', (self.server / 'checked-out-compose').read_text())
        self.assertEqual(self.second, self.git(self.server, 'rev-parse', 'HEAD'))

if __name__ == '__main__':
    unittest.main()
