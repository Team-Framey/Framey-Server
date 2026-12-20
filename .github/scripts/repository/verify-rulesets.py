#!/usr/bin/env python3

import argparse
import json
import sys

def verify(rules: list, required: list[str]) -> list[str]:
    if not isinstance(rules, list) or any(not isinstance(rule, dict) for rule in rules):
        raise ValueError('Expected an array of effective branch rules')
    contexts = set()
    for rule in rules:
        if rule.get('type') != 'required_status_checks':
            continue
        for check in rule.get('parameters', {}).get('required_status_checks', []):
            contexts.add(check['context'])
    return sorted(set(required) - contexts)

def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument('--branch', required=True)
    parser.add_argument('--required-check', action='append', default=[])
    args = parser.parse_args()
    try:
        pages = json.load(sys.stdin)
        if not isinstance(pages, list) or any(not isinstance(page, list) for page in pages):
            raise ValueError('Expected paginated effective branch rule arrays')
        rules = [rule for page in pages for rule in page]
        missing = verify(rules, args.required_check or ['CI Required'])
    except (ValueError, KeyError, TypeError) as error:
        print(f'Invalid rules for {args.branch}: {error}', file=sys.stderr)
        return 1
    if missing:
        print(f'{args.branch}: missing required rules: {", ".join(missing)}', file=sys.stderr)
        return 1
    print(f'{args.branch}: required checks verified')
    return 0

if __name__ == '__main__':
    sys.exit(main())
