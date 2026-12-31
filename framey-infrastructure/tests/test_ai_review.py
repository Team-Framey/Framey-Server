import importlib.util
import json
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REVIEW_SCRIPTS = ROOT / '.github/scripts/ai/review'
WORKFLOWS = ROOT / '.github/workflows'


def load(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


prepare = load('prepare_analysis', REVIEW_SCRIPTS / 'prepare-analysis.py')
validate = load('validate_issues', REVIEW_SCRIPTS / 'validate-issues.py')


class GitFixture(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.git('init', '-q')
        self.git('config', 'user.email', 'test@example.invalid')
        self.git('config', 'user.name', 'test')

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def write(self, relative: str, content: str):
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding='utf-8')

    def commit(self, message='fixture') -> str:
        self.git('add', '-A')
        self.git('commit', '-qm', message)
        return self.git('rev-parse', 'HEAD')

    def run_script(self, script: Path, *args):
        return subprocess.run(['python3', str(script), *args], cwd=self.root, text=True, capture_output=True)


class DiffPreparationTest(GitFixture):
    def prepare_diff(self, base, head, **limits):
        out = self.root / '.analysis'
        args = ['diff', '--base', base, '--head', head, '--out', str(out)]
        for key, value in limits.items():
            args += [f'--{key.replace("_", "-")}', str(value)]
        result = self.run_script(REVIEW_SCRIPTS / 'prepare-analysis.py', *args)
        self.assertEqual(0, result.returncode, result.stderr)
        return (out / 'pr-diff.diff').read_text(), json.loads((out / 'diff-meta.json').read_text())

    def test_excluded_files_do_not_enter_the_diff(self):
        self.write('README.txt', 'base\n')
        base = self.commit()
        self.write('framey-application/member-service/src/main/java/A.java', 'class A {}\n')
        self.write('.claude/reports/pr-1-review.md', 'old report\n')
        self.write('docs/img/logo.png', 'binary\n')
        self.write('gradle/wrapper/gradle-wrapper.jar', 'x\n')
        self.write('package-lock.json', '{}\n')
        head = self.commit()

        diff, meta = self.prepare_diff(base, head)

        self.assertIn('A.java', diff)
        for excluded in ('pr-1-review.md', 'logo.png', 'gradle-wrapper.jar', 'package-lock.json'):
            self.assertNotIn(excluded, diff)
        self.assertEqual(4, len(meta['excluded']))
        self.assertTrue(meta['complete'])

    def test_total_size_limit_omits_lower_priority_files_and_reports_them(self):
        self.write('README.txt', 'base\n')
        base = self.commit()
        self.write('svc/src/main/java/Main.java', 'class Main {}\n' * 40)
        self.write('svc/src/test/java/MainTest.java', 'class MainTest {}\n' * 40)
        self.write('notes.txt', 'text\n' * 40)
        head = self.commit()

        diff, meta = self.prepare_diff(base, head, max_bytes=900, max_file_bytes=900)

        self.assertIn('Main.java', diff)
        self.assertFalse(meta['complete'])
        self.assertTrue(meta['omittedByLimit'] or meta['truncatedFiles'])
        self.assertLessEqual(len(diff.encode()), 900 + 200)

    def test_oversized_single_file_is_truncated_on_a_line_boundary(self):
        self.write('README.txt', 'base\n')
        base = self.commit()
        self.write('svc/src/main/java/Big.java', ''.join(f'int v{i} = {i};\n' for i in range(500)))
        head = self.commit()

        diff, meta = self.prepare_diff(base, head, max_file_bytes=1000)

        self.assertEqual(['svc/src/main/java/Big.java'], meta['truncatedFiles'])
        self.assertIn('[TRUNCATED', diff)
        self.assertNotIn('int v499', diff)


class DocsOnlyTest(GitFixture):
    def docs_only(self, filenames):
        files = self.root / 'files.json'
        files.write_text(json.dumps([{'filename': name} for name in filenames]))
        result = self.run_script(REVIEW_SCRIPTS / 'prepare-analysis.py', 'docs-only', '--files', str(files))
        self.assertEqual(0, result.returncode, result.stderr)
        return result.stdout.strip() == 'true'

    def test_documents_and_images_only(self):
        self.assertTrue(
            self.docs_only(['docs/guide-docs/a.md', 'README.md', 'docs/img/x.png', '.claude/reports/pr-1.md']))

    def test_any_code_or_workflow_change_requires_analysis(self):
        self.assertFalse(self.docs_only(['docs/a.md', 'framey-application/member-service/src/main/java/A.java']))
        self.assertFalse(self.docs_only(['docs/a.md', '.github/workflows/ci.yml']))

    def test_empty_change_list_is_not_docs_only(self):
        self.assertFalse(self.docs_only([]))

    def test_workflow_gate_regex_matches_script_patterns(self):
        text = (WORKFLOWS / 'ai-architecture-review.yml').read_text()
        regex = re.search(r"docs_regex='([^']+)'", text).group(1)
        samples = ['docs/a.md', 'README.md', 'x/y.md', '.claude/reports/pr-1.md', 'docs/img/a.png', 'a/b.svg',
                   'framey-application/a/A.java', '.github/workflows/a.yaml', 'build.gradle', 'CLAUDE.md.bak',
                   '.claude/commands/pr-verify.md', '.claude/skills/x/SKILL.md']
        for sample in samples:
            self.assertEqual(prepare.matches(sample, prepare.DOC_ONLY_PATTERNS), bool(re.match(regex, sample)), sample)


class GuidelinePreparationTest(GitFixture):
    CLAUDE = ('# CLAUDE\n\nintro\n\n## Project Summary\nsummary\n\n## Essential Commands\ncommands\n\n'
              '## Architecture\narch rules\n\n## CI/CD (dev)\ndeploy details\n\n## Testing\ntest rules\n')

    def setUp(self):
        super().setUp()
        self.write('CLAUDE.md', self.CLAUDE)
        self.write('.claude/commands/pr-verify.md', 'trusted prompt\n')
        self.write('.claude/skills/persistence/SKILL.md', 'persistence skill\n')
        self.write('.claude/skills/api-design/SKILL.md', 'api skill\n')
        self.write('.claude/skills/custom/SKILL.md', 'custom skill\n')
        self.base = self.commit('base')

    def prepare(self, changed, head_edits=None):
        for relative, content in (head_edits or {}).items():
            self.write(relative, content)
        head = self.commit('head') if head_edits else self.base
        files = self.root / 'files.json'
        files.write_text(json.dumps([{'filename': name} for name in changed]))
        out = self.root / '.analysis/guidelines'
        args = ['guidelines', '--base', self.base, '--files', str(files), '--out', str(out)]
        result = self.run_script(REVIEW_SCRIPTS / 'prepare-analysis.py', *args)
        return result, out

    def test_guidelines_come_from_base_not_from_the_pr(self):
        result, out = self.prepare(
            ['svc/src/main/java/a/persistence/Repo.java'],
            head_edits={'CLAUDE.md': '## Architecture\nPR가 바꾼 규칙\n',
                        '.claude/commands/pr-verify.md': 'PR가 바꾼 지침\n'})
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual('trusted prompt\n', (out / 'pr-verify.md').read_text())
        self.assertIn('arch rules', (out / 'CLAUDE.md').read_text())
        self.assertNotIn('PR가 바꾼', (out / 'CLAUDE.md').read_text())

    def test_irrelevant_claude_sections_and_skills_are_left_out(self):
        result, out = self.prepare(['svc/src/main/java/a/persistence/Repo.java'])
        self.assertEqual(0, result.returncode, result.stderr)
        text = (out / 'CLAUDE.md').read_text()
        for kept in ('summary', 'arch rules', 'test rules'):
            self.assertIn(kept, text)
        self.assertNotIn('commands', text)
        self.assertNotIn('deploy details', text)
        self.assertTrue((out / 'skills/persistence/SKILL.md').exists())
        self.assertTrue((out / 'skills/custom/SKILL.md').exists(), '힌트가 없는 스킬은 항상 포함')
        self.assertFalse((out / 'skills/api-design/SKILL.md').exists())
        manifest = json.loads((out / 'manifest.json').read_text())
        self.assertLess(manifest['includedBytes'], manifest['originalBytes'])

    def test_deploy_section_is_included_only_for_infrastructure_changes(self):
        result, out = self.prepare(['framey-infrastructure/scripts/deployment/deploy-dev.sh'])
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn('deploy details', (out / 'CLAUDE.md').read_text())

    def test_missing_prompt_in_base_fails(self):
        self.git('rm', '-q', '.claude/commands/pr-verify.md')
        self.base = self.commit('remove prompt')
        result, _ = self.prepare(['a.java'])
        self.assertNotEqual(0, result.returncode)


class IssueEvidenceTest(GitFixture):
    def setUp(self):
        super().setUp()
        self.write('svc/Service.java',
                   'class Service {\n  void create() {\n    repository.save(member);\n    publisher.publish(event);\n  }\n}\n')
        self.ref = self.commit()

    def check(self, issues):
        issues_file = self.root / 'issues.json'
        rejected = self.root / 'rejected.json'
        issues_file.write_text(json.dumps(issues))
        result = self.run_script(REVIEW_SCRIPTS / 'validate-issues.py', '--issues', str(issues_file),
                                 '--ref', self.ref, '--pr', '1', '--rejected', str(rejected))
        self.assertEqual(0, result.returncode, result.stderr)
        return json.loads(issues_file.read_text()), json.loads(rejected.read_text())

    def issue(self, **overrides):
        base = {'title': 't', 'severity': 'major', 'category': 'architecture', 'dedup_key': 'k:1', 'body': 'b', 'pr': 1,
                'files': ['svc/Service.java'],
                'evidence': [{'path': 'svc/Service.java', 'line': 3, 'snippet': 'repository.save(member);'}]}
        return base | overrides

    def test_valid_issue_is_accepted(self):
        accepted, rejected = self.check([self.issue()])
        self.assertEqual(1, len(accepted))
        self.assertEqual([], rejected)

    def test_nonexistent_file_is_rejected(self):
        accepted, rejected = self.check([self.issue(files=['svc/Missing.java'])])
        self.assertEqual([], accepted)
        self.assertIn('Missing or invalid file', rejected[0]['reasons'][0])

    def test_line_outside_file_is_rejected(self):
        accepted, rejected = self.check(
            [self.issue(evidence=[{'path': 'svc/Service.java', 'line': 99, 'snippet': 'x'}])])
        self.assertEqual([], accepted)
        self.assertIn('line exceeds file length', rejected[0]['reasons'][0])

    def test_snippet_not_near_the_line_is_rejected(self):
        accepted, rejected = self.check(
            [self.issue(evidence=[{'path': 'svc/Service.java', 'line': 1, 'snippet': 'publisher.publish(event);'}])])
        self.assertEqual([], accepted)
        self.assertIn('snippet does not match source', rejected[0]['reasons'][0])

    def test_snippet_within_window_matches_despite_whitespace(self):
        accepted, _ = self.check(
            [self.issue(evidence=[{'path': 'svc/Service.java', 'line': 4, 'snippet': 'repository.save(member);'}])])
        self.assertEqual(1, len(accepted))

    def test_minor_issue_without_evidence_survives_rejected_ones(self):
        issue = self.issue(severity='minor')
        del issue['evidence']
        bad = self.issue(dedup_key='k:2', files=['nope.java'])
        accepted, rejected = self.check([issue, bad])
        self.assertEqual(['k:1'], [item['dedup_key'] for item in accepted])
        self.assertEqual(['k:2'], [item['dedup_key'] for item in rejected])

    def test_major_issue_without_evidence_fails_validation(self):
        issue = self.issue()
        del issue['evidence']
        issues_file = self.root / 'issues.json'
        issues_file.write_text(json.dumps([issue]))
        result = self.run_script(REVIEW_SCRIPTS / 'validate-issues.py', '--issues', str(issues_file),
                                 '--ref', self.ref, '--pr', '1')
        self.assertEqual(1, result.returncode)

    def test_infra_category_alias_is_unified(self):
        accepted, _ = self.check([self.issue(category='infra')])
        self.assertEqual('infrastructure', accepted[0]['category'])


if __name__ == '__main__':
    unittest.main()
