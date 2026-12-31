from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]

EXPECTED_SCRIPT_DIRECTORIES = {
    '.github/scripts': {'ci', 'cd', 'repository', 'ai'},
    '.github/scripts/ai': {'review', 'compound'},
    'framey-infrastructure/scripts': {'deployment', 'rollback', 'maintenance', 'verification', 'lib'},
    'framey-infrastructure/docker': {'dev', 'local', 'test'},
}
EXPECTED_WORKFLOWS = {
    'ci.yml', 'cd-dev.yml', 'ai-architecture-review.yml', 'ai-compound.yml', 'ai-compound-badge.yml',
    'repository-dependabot.yml',
}
KEBAB = re.compile(r'^[a-z0-9]+(-[a-z0-9]+)*$')
SNAKE = re.compile(r'^[a-z0-9]+(_[a-z0-9]+)*$')
CONVENTION_ROOTS = ('.github', 'framey-infrastructure')
FIXED_NAME_FILES = {'.github/pull_request_template.md', '.github/dependabot.yml'}
LEGACY_REFERENCES = {'framey-infrastructure/docker/dev/docker-compose.dev.yaml'}
PATH_PATTERN = re.compile(
    r'(?:\.github/(?:scripts|workflows)|framey-infrastructure/(?:scripts|nginx|systemd|swagger-dev|docker))'
    r'/[A-Za-z0-9_./-]*[A-Za-z0-9_]')
GENERATED_AT_RUNTIME = {'framey-infrastructure/docker/dev/.docker-compose-previous.yml'}
SCANNED = ['CLAUDE.md', 'COMPOUND_ENGINEERING.md', '.dockerignore',
           '.claude/commands', '.claude/skills', 'docs/guide-docs', '.github/workflows',
           'framey-infrastructure/scripts', 'framey-infrastructure/docker']


def scanned_files():
    for name in SCANNED:
        path = ROOT / name
        for item in ([path] if path.is_file() else sorted(path.rglob('*'))):
            if item.is_file() and item.suffix in {'', '.md', '.yaml', '.yml', '.sh', '.py'} \
                and '__pycache__' not in item.parts:
                yield item


class RepositoryLayoutTest(unittest.TestCase):
    def test_script_directories_match_the_agreed_layout(self):
        for parent, expected in EXPECTED_SCRIPT_DIRECTORIES.items():
            actual = {item.name for item in (ROOT / parent).iterdir() if item.is_dir() and item.name != '__pycache__'}
            self.assertEqual(expected, actual, parent)

    def test_workflows_use_the_agreed_file_names(self):
        names = {item.name for item in (ROOT / '.github/workflows').iterdir()}
        self.assertEqual(EXPECTED_WORKFLOWS, names)
        self.assertIn('uses: ./.github/workflows/ci.yml', (ROOT / '.github/workflows/cd-dev.yml').read_text())

    def test_file_and_directory_names_follow_the_convention(self):
        violations = []
        for root_name in CONVENTION_ROOTS:
            for item in sorted((ROOT / root_name).rglob('*')):
                relative = item.relative_to(ROOT).as_posix()
                if '__pycache__' in item.parts or item.name.startswith('.') or relative in FIXED_NAME_FILES:
                    continue
                if item.is_dir():
                    if not KEBAB.match(item.name):
                        violations.append(f'디렉터리는 kebab-case여야 한다: {relative}')
                elif item.suffix in {'.yaml', '.yml'}:
                    if item.suffix != '.yml':
                        violations.append(f'YAML 확장자는 .yml로 통일한다: {relative}')
                    elif not KEBAB.match(item.stem):
                        violations.append(f'YAML 파일명은 kebab-case여야 한다: {relative}')
                elif item.suffix == '.sh' and not KEBAB.match(item.stem):
                    violations.append(f'셸 스크립트는 kebab-case여야 한다: {relative}')
                elif item.suffix == '.py':
                    is_module = item.parent.name == 'lib' or item.parent.name == 'tests'
                    if is_module and not (SNAKE.match(item.stem)):
                        violations.append(f'import되는 Python 모듈은 snake_case여야 한다: {relative}')
                    elif not is_module and not KEBAB.match(item.stem):
                        violations.append(f'실행 Python 스크립트는 kebab-case여야 한다: {relative}')
        self.assertEqual([], violations)

    def test_every_referenced_repository_path_exists(self):
        missing = set()
        for file in scanned_files():
            for match in PATH_PATTERN.finditer(file.read_text(errors='ignore')):
                reference = match.group(0)
                following = file.read_text(errors='ignore')[match.end():match.end() + 2]
                if '*' in reference or following == '.{' or reference in GENERATED_AT_RUNTIME \
                    or reference in LEGACY_REFERENCES:
                    continue
                if not (ROOT / reference).exists():
                    missing.add(f'{file.relative_to(ROOT)}: {reference}')
        self.assertEqual(set(), missing)

    def test_services_use_the_shared_logging_configuration(self):
        sources = [path for path in ROOT.glob('framey-*/**/src/**/*')
                   if path.is_file() and 'build' not in path.relative_to(ROOT).parts]
        configs = [path.relative_to(ROOT).as_posix() for path in sources
                   if re.match(r'(logback|log4j2?|logging)\b.*\.(xml|groovy|properties|ya?ml|json)$', path.name)]
        self.assertEqual(['framey-monitoring/src/main/resources/logback-spring.xml'], configs)
        overrides = [path.relative_to(ROOT).as_posix() for path in sources
                     if path.name.startswith('application') and path.suffix in {'.yaml', '.yml', '.properties'}
                     and re.search(r'^logging\.config\b|^logging:[ \t]*\n(?:[ \t]+.*\n|[ \t]*\n)*?[ \t]+config:',
                                   path.read_text(), re.MULTILINE)]
        self.assertEqual([], overrides)
        for build in sorted((ROOT / 'framey-application').glob('*/build.gradle')):
            self.assertRegex(build.read_text(), r"""implementation project\(['"]:framey-monitoring['"]\)""", str(build))

    def test_hibernate_sql_does_not_bypass_shared_logging(self):
        for config in sorted((ROOT / 'framey-application').glob('*/src/*/resources/application*.yaml')):
            self.assertNotRegex(config.read_text(), r'show[-_]sql:\s*true', str(config))
        text = (ROOT / 'framey-monitoring/src/main/resources/logback-spring.xml').read_text()
        self.assertIn('<logger name="org.hibernate.SQL" level="DEBUG"/>', text)

    def test_log_appenders_mask_sensitive_data(self):
        text = (ROOT / 'framey-monitoring/src/main/resources/logback-spring.xml').read_text()
        self.assertEqual(text.count('<encoder'),
                         text.count('<layout class="framey.monitoring.logging.MaskingPatternLayout">'))


if __name__ == '__main__':
    unittest.main()
