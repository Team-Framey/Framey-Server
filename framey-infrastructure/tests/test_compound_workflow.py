import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]

@unittest.skipUnless(importlib.util.find_spec('yaml'), 'PyYAML이 설치된 Python이 필요하다')
class CompoundWorkflowTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.git('init', '-q')
        self.git('config', 'user.email', 'test@example.invalid')
        self.git('config', 'user.name', 'test')
        self.old = self.root / 'claude-review-docs/solutions/infrastructure/solution.md'
        self.old.parent.mkdir(parents=True)
        self.old.write_text('---\nissue: 10\n---\n' + 'old knowledge\n' * 30)
        (self.root / 'CLAUDE.md').write_text('existing rules\n')
        self.commit()
        self.base = self.git('rev-parse', 'HEAD')
        # gh 스텁은 저장소 밖에 둔다. 저장소 안에 두면 커밋되어 변경 파일로 집계.
        self.stubs = tempfile.TemporaryDirectory()
        self.addCleanup(self.stubs.cleanup)
        self.binary = Path(self.stubs.name)
        (self.binary / 'gh').write_text('''#!/bin/bash
node='{"number":42,"repository":{"nameWithOwner":"test/repo"}}'
[[ "${CLOSING_ISSUES:-42}" == none ]] && node=''
case "$*" in
  *graphql*) echo "[{\\"data\\":{\\"repository\\":{\\"pullRequest\\":{\\"closingIssuesReferences\\":{\\"nodes\\":[$node]}}}}}]" ;;
  *issues/42*) echo '{"labels":[{"name":"claude-review"}]}' ;;
  *pulls/1*) if [[ -n "$node" ]]; then echo '{"body":"Closes #42"}'; else echo '{"body":""}'; fi ;;
  *) exit 1 ;;
esac
''')
        (self.binary / 'gh').chmod(0o700)

    def git(self, *args):
        return subprocess.check_output(['git', '-C', str(self.root), *args], text=True).strip()

    def commit(self):
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')

    def move(self):
        destination = self.root / 'docs/claude-review-docs/solutions/infrastructure/old.md'
        destination.parent.mkdir(parents=True)
        self.old.rename(destination)
        return destination

    def verify(self, closing='42'):
        head = self.git('rev-parse', 'HEAD')
        result = subprocess.run([sys.executable, '-I', str(ROOT / '.github/scripts/ai/compound/verify-compound.py')], cwd=self.root,
                                env=dict(os.environ, GH_TOKEN='fixture', REPO='test/repo', PR_NUMBER='1',
                                         BASE_SHA=self.base, HEAD_SHA=head, GITHUB_OUTPUT=str(self.root / 'output'),
                                         CLOSING_ISSUES=closing, PATH=f'{self.binary}:{os.environ["PATH"]}'),
                                text=True, capture_output=True)
        self.assertEqual(0, result.returncode, result.stderr + result.stdout)
        return (self.root / 'output').read_text(), result.stdout + result.stderr

    def add_evidence(self, issue):
        plan = self.root / 'docs/claude-review-docs/plans/new.md'
        plan.parent.mkdir(parents=True)
        plan.write_text('Plan for current issue\n')
        solution = self.root / 'docs/claude-review-docs/solutions/infrastructure/new.md'
        solution.write_text(f'---\ntitle: current fix\ncategory: infrastructure\ntags: [ci]\nissue: {issue}\napplied_to: [CLAUDE.md]\n---\nSolution\n')
        (self.root / 'CLAUDE.md').write_text('existing rules\nnew rule\n')

    def test_mixed_move_and_valid_new_evidence_passes(self):
        old = self.move()
        self.add_evidence(42)
        self.commit()
        output, log = self.verify()
        self.assertIn('result=pass', output)
        self.assertNotIn('issue: 42', old.read_text())
        self.assertNotIn('old.md:', log)

    def test_mixed_move_does_not_exempt_wrong_new_issue(self):
        self.move()
        self.add_evidence(43)
        self.commit()
        output, log = self.verify()
        self.assertIn('result=fail', output)
        self.assertIn('Issue #42에 대한 유효한 Solution 기록이 없습니다', log)
        self.assertNotIn('old.md:', log)

    def test_move_is_not_evidence_for_code_fix(self):
        self.move()
        (self.root / 'code.java').write_text('changed\n')
        self.commit()
        output, log = self.verify()
        self.assertIn('result=fail', output)
        self.assertIn('신규 또는 수정된 Plan 기록이 없습니다', log)

    def test_pure_move_without_claude_issue_is_not_applicable(self):
        self.move()
        self.commit()
        output, _ = self.verify(closing='none')
        self.assertIn('result=not-applicable', output)

    def test_pure_move_with_claude_issue_has_no_evidence(self):
        self.move()
        self.commit()
        output, log = self.verify()
        self.assertIn('result=fail', output)
        self.assertIn('신규 또는 수정된 Plan 기록이 없습니다', log)

    def test_identical_file_moved_from_outside_docs_counts_as_new_document(self):
        # 문서 영역 밖의 파일을 내용 그대로 plans로 옮기면 git은 R100이지만 사실상 새 문서다.
        scratch = self.root / 'scratch/plan.md'
        scratch.parent.mkdir()
        scratch.write_text('plan content\n' * 30)
        self.commit()
        self.base = self.git('rev-parse', 'HEAD')
        destination = self.root / 'docs/claude-review-docs/plans/new-plan.md'
        destination.parent.mkdir(parents=True)
        scratch.rename(destination)
        self.commit()
        _, log = self.verify()
        self.assertIn('문서 영역 외부에서 이동', log)
        self.assertNotIn('문서 위치 이동 제외', log)

    def test_document_area_move_is_still_excluded(self):
        self.move()
        self.commit()
        _, log = self.verify()
        self.assertIn('문서 위치 이동 제외', log)

    def test_verifier_does_not_execute_helpers_from_the_pr_checkout(self):
        # PR이 같은 위치에 compound-changes.py를 심어도 base의 스크립트 옆 파일
        planted = self.root / '.github/scripts/ai/compound'
        planted.mkdir(parents=True)
        (planted / 'compound-changes.py').write_text('print("docs/claude-review-docs/plans/forged.md")\n')
        self.move()
        self.commit()
        output, log = self.verify()
        self.assertNotIn('forged.md', log)
        self.assertIn('result=fail', output)

if __name__ == '__main__':
    unittest.main()
