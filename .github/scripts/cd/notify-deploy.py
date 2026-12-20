#!/usr/bin/env python3

import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

from collections.abc import Mapping

VALID_RESULTS = {
    "success",
    "failure",
    "cancelled",
    "skipped",
}

STATUS_ICONS = {
    "success": "✅",
    "failure": "🔴",
    "blocked": "🟡",
    "cancelled": "🟠",
    "skipped": "🟠",
}

WEBHOOK_HOSTS = {
    "discord.com",
    "discordapp.com",
}

WEBHOOK_PATH = re.compile(
    r"/api(?:/v[0-9]+)?/webhooks/[0-9]+/[A-Za-z0-9._-]+"
)

REQUEST_TIMEOUT = 15

class NoRedirectHandler(urllib.request.HTTPRedirectHandler):

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def deployment_status(ci: str, deploy: str) -> str:
    if ci not in VALID_RESULTS or deploy not in VALID_RESULTS:
        raise ValueError("Invalid workflow result")

    if ci == "cancelled" or deploy == "cancelled":
        return "cancelled"

    if ci != "success":
        return "blocked"

    return deploy

def payload(env: Mapping[str, str]) -> dict:
    ci = env["CI_RESULT"]
    deploy = env["DEPLOY_RESULT"]

    status = deployment_status(ci, deploy)
    icon = STATUS_ICONS[status]

    repository = env["GITHUB_REPOSITORY"]
    sha = env["GITHUB_SHA"]
    server = env["GITHUB_SERVER_URL"].rstrip("/")
    run_id = env["GITHUB_RUN_ID"]

    run_url = f"{server}/{repository}/actions/runs/{run_id}"

    content = (
        f"{icon} FRAMEY DEV: **{status}**\n"
        f"{repository} `{sha[:12]}`\n"
        f"CI: {ci} / Deploy: {deploy}\n"
        f"{run_url}"
    )

    return {
        "allowed_mentions": {"parse": []},
        "content": content,
    }

def write_summary(content: str) -> None:
    summary = os.environ.get("GITHUB_STEP_SUMMARY")

    if not summary:
        return

    with open(summary, "a", encoding="utf-8") as output:
        output.write(content + "\n")

def validate_webhook(webhook: str) -> None:
    url = urllib.parse.urlsplit(webhook)

    if (
        url.scheme != "https"
        or url.netloc not in WEBHOOK_HOSTS
        or not WEBHOOK_PATH.fullmatch(url.path)
        or url.fragment
    ):
        raise ValueError("Invalid Discord webhook URL")

def send_notification(webhook: str, data: dict) -> None:
    validate_webhook(webhook)

    request = urllib.request.Request(
        webhook,
        data=json.dumps(data, ensure_ascii=False).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "User-Agent": "Framey-Deploy-Notifier/1.0",
        },
        method="POST",
    )

    opener = urllib.request.build_opener(NoRedirectHandler())

    with opener.open(request, timeout=REQUEST_TIMEOUT) as response:
        if not 200 <= response.status < 300:
            raise RuntimeError(
                f"Unexpected Discord response: HTTP {response.status}"
            )

    print("✅ Discord 배포 결과 알림 전송 완료")

def main() -> int:
    try:
        data = payload(os.environ)

        write_summary(data["content"])

        webhook = os.environ.get("DISCORD_DEPLOY_WEBHOOK_URL", "")

        if not webhook:
            print(
                "::warning::DISCORD_DEPLOY_WEBHOOK_URL is not configured; "
                "Discord notification skipped"
            )

            return 0

        send_notification(webhook, data)

    except KeyError as exc:
        print(
            f"::error::Missing required environment variable: {exc.args[0]}",
            file=sys.stderr,
        )

        return 1

    except urllib.error.HTTPError as exc:
        print(
            f"::error::Discord notification failed: HTTP {exc.code}",
            file=sys.stderr,
        )

        return 1

    except (urllib.error.URLError, TimeoutError):
        print(
            "::error::Discord notification failed: network error or timeout",
            file=sys.stderr,
        )

        return 1

    except ValueError:
        print(
            "::error::Invalid workflow result or Discord webhook configuration",
            file=sys.stderr,
        )

        return 1

    except (OSError, RuntimeError):
        print(
            "::error::Failed to process deployment notification",
            file=sys.stderr,
        )

        return 1

    return 0

if __name__ == "__main__":
    sys.exit(main())
