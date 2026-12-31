import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class HooksTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        subprocess.run(['git', 'init', '-q', str(self.root)], check=True)
        subprocess.run(['git', '-C', str(self.root), '-c', 'user.name=t', '-c', 'user.email=t@t',
                        'commit', '-q', '--allow-empty', '-m', 'init'], check=True)
        compose = self.root / 'framey-infrastructure/docker/test/docker-compose-test.yml'
        compose.parent.mkdir(parents=True)
        compose.write_text('services: {}\n')
        self.binary = self.root / 'bin'
        self.binary.mkdir()
        self.stub('gradlew', 'printf "%s\\n" "$*" >>"$FIXTURE/gradle-calls"\n', self.root)
        self.stub('docker', '''printf '%s\\n' "$*" >>"$FIXTURE/docker-calls"
if [[ "${DOCKER_DOWN:-false}" == true ]]; then exit 1; fi
''', self.binary)
        (self.root / '.gitignore').write_text('gradle-calls\ndocker-calls\n')
        subprocess.run(['git', '-C', str(self.root), 'add', '-A'], check=True)
        subprocess.run(['git', '-C', str(self.root), '-c', 'user.name=t', '-c', 'user.email=t@t',
                        'commit', '-q', '-m', 'fixture'], check=True)

    SETTINGS = """rootProject.name = 'server'

include ':framey-common:framey-web'
include ':framey-monitoring'
include ':framey-application:member-service'
include ':framey-application:collage-service'
"""

    def write_settings(self, text=None):
        (self.root / 'settings.gradle').write_text(self.SETTINGS if text is None else text)

    def stage(self, relative, content='class Fixture {}'):
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        subprocess.run(['git', '-C', str(self.root), 'add', '--', relative], check=True)

    def gradle_calls(self):
        calls = self.root / 'gradle-calls'
        return calls.read_text() if calls.exists() else ''

    def stub(self, name, body, directory):
        path = directory / name
        path.write_text('#!/bin/bash\n' + body)
        path.chmod(0o700)

    def hook(self, name, **env):
        head = subprocess.check_output(['git', '-C', str(self.root), 'rev-parse', 'HEAD'], text=True).strip()
        clean = {key: value for key, value in os.environ.items() if not key.startswith('TEST_')}
        return subprocess.run(['bash', str(ROOT / '.githooks' / name)], cwd=self.root,
                              input=f'refs/heads/topic {head} refs/heads/topic def\n', capture_output=True, text=True,
                              env=dict(clean, FIXTURE=str(self.root), PATH=f'{self.binary}:{os.environ["PATH"]}') | env)

    def test_docker_down_stops_push_with_clear_error(self):
        result = self.hook('pre-push', DOCKER_DOWN='true')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('Docker', result.stdout + result.stderr)
        self.assertFalse((self.root / 'gradle-calls').exists())

    def test_external_requires_complete_test_environment(self):
        result = self.hook('pre-push', TEST_INFRA_MODE='external', TEST_DB_URL='jdbc:test')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('TEST_DB_USER', result.stderr)
        self.assertFalse((self.root / 'docker-calls').exists())

    def test_external_does_not_start_local_docker(self):
        result = self.hook('pre-push', TEST_INFRA_MODE='external', TEST_DB_URL='jdbc:test',
                           TEST_DB_USER='test', TEST_DB_PASSWORD='test', TEST_RABBITMQ_HOST='external',
                           TEST_RABBITMQ_PORT='5672', TEST_RABBITMQ_USER='test', TEST_RABBITMQ_PASSWORD='test',
                           TEST_REDIS_HOST='external', TEST_REDIS_PORT='6379', TEST_REDIS_PASSWORD='test')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertFalse((self.root / 'docker-calls').exists())
        self.assertEqual('check', (self.root / 'gradle-calls').read_text().strip())

    def test_default_local_waits_for_both_services(self):
        result = self.hook('pre-push')
        self.assertEqual(0, result.returncode, result.stderr)
        calls = (self.root / 'docker-calls').read_text()
        self.assertIn('up -d --wait --wait-timeout 120 postgres rabbitmq redis', calls)

    def test_precommit_handles_spaces_in_main_java_path(self):
        self.write_settings()
        self.stage('framey-application/member-service/src/main/java/With Space.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(':framey-application:member-service:checkstyleMain', self.gradle_calls())

    def test_precommit_single_staged_file_is_not_skipped(self):
        self.write_settings()
        self.stage('framey-monitoring/src/main/java/Only.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(':framey-monitoring:checkstyleMain', self.gradle_calls().strip())

    def test_precommit_stops_when_git_diff_fails(self):
        self.write_settings()
        self.stage('framey-monitoring/src/main/java/Only.java')
        broken = self.root / 'broken-index'
        broken.write_text('not an index')
        result = self.hook('pre-commit', GIT_INDEX_FILE=str(broken))
        self.assertNotEqual(0, result.returncode)
        self.assertIn('스테이징 파일 조회 실패', result.stderr)
        self.assertNotIn('검사 생략', result.stdout)
        self.assertEqual('', self.gradle_calls())

    def test_precommit_discovers_new_module_from_settings(self):
        self.write_settings(self.SETTINGS + "include ':framey-application:payment-service'\n")
        self.stage('framey-application/payment-service/src/main/java/Pay.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(':framey-application:payment-service:checkstyleMain', self.gradle_calls())

    def test_precommit_parses_multiple_and_double_quoted_includes(self):
        self.write_settings('include ":a:one", ":a:two"\n// include \':a:commented\'\n')
        self.stage('a/one/src/main/java/One.java')
        self.stage('a/two/src/test/java/TwoTest.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual({':a:one:checkstyleMain', ':a:two:checkstyleTest'}, set(self.gradle_calls().split()))

    def test_precommit_checks_test_sources_with_checkstyle_test(self):
        self.write_settings()
        self.stage('framey-application/member-service/src/test/java/FixtureTest.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(':framey-application:member-service:checkstyleTest', self.gradle_calls().strip())

    def test_precommit_deduplicates_main_and_test_tasks_per_module(self):
        self.write_settings()
        self.stage('framey-application/member-service/src/main/java/A.java')
        self.stage('framey-application/member-service/src/main/java/B.java')
        self.stage('framey-application/member-service/src/test/java/ATest.java')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(sorted([':framey-application:member-service:checkstyleMain',
                                 ':framey-application:member-service:checkstyleTest']),
                         sorted(self.gradle_calls().split()))

    def test_precommit_checkstyle_rule_change_runs_all_modules(self):
        for name in ('framey-common/checkstyle/naver-checkstyle-rules.xml',
                     'framey-common/checkstyle/naver-checkstyle-suppressions.xml',
                     'build.gradle', 'settings.gradle'):
            with self.subTest(name=name):
                (self.root / 'gradle-calls').unlink(missing_ok=True)
                self.write_settings()
                self.stage(name, self.SETTINGS + '\n' if name == 'settings.gradle' else '<module/>')
                result = self.hook('pre-commit')
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual('checkstyleMain checkstyleTest', self.gradle_calls().strip())
                subprocess.run(['git', '-C', str(self.root), 'reset', '-q'], check=True)

    def test_precommit_warns_about_sentence_comments_without_blocking(self):
        self.write_settings()
        self.stage('framey-monitoring/src/main/java/토큰.java',
                   'class Fixture {\n'
                   '    // 토큰 재발급\n'
                   '    // 토큰을 재발급한다.\n'
                   '    int count; // 횟수를 저장합니다\n'
                   '    String url = "https://framey.kr/있다";\n'
                   '}\n')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn('토큰.java:3:', result.stderr)
        self.assertIn('토큰.java:4:', result.stderr)
        self.assertNotIn('토큰.java:2:', result.stderr)
        self.assertNotIn('토큰.java:5:', result.stderr)
        self.assertIn(':framey-monitoring:checkstyleMain', self.gradle_calls())

    def test_precommit_ignores_existing_sentence_comments(self):
        self.write_settings()
        path = 'framey-monitoring/src/main/java/Only.java'
        self.stage(path, '// 기존 설명이다.\nclass Only {}\n')
        subprocess.run(['git', '-C', str(self.root), '-c', 'user.name=t', '-c', 'user.email=t@t',
                        'commit', '-q', '-m', 'existing'], check=True)
        self.stage(path, '// 기존 설명이다.\nclass Only { int a; }\n')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertNotIn('문장형 주석', result.stderr)

    def test_precommit_non_java_change_skips_gradle(self):
        self.write_settings()
        self.stage('README.md', '# readme')
        result = self.hook('pre-commit')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual('', self.gradle_calls())

    def test_precommit_gradle_failure_blocks_commit(self):
        self.write_settings()
        self.stub('gradlew', 'exit 1\n', self.root)
        self.stage('framey-monitoring/src/main/java/Only.java')
        result = self.hook('pre-commit')
        self.assertNotEqual(0, result.returncode)
        self.assertIn('Checkstyle 검증 실패', result.stderr)


if __name__ == '__main__':
    unittest.main()
