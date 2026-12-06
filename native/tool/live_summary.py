#!/usr/bin/env python3
"""What the live job's probes said, on the run's summary page.

    python3 -I native/tool/live_summary.py <native dir>

Reads the JUnit reports the live job's test tasks wrote
(<module>/build/test-results/<task>/TEST-*.xml) and lists the probes that
failed, those skipped as inconclusive with the reasons they logged, and those
that passed with a part left unread. A reason is a `LIVE inconclusive:` line:
a read the network did not serve (a rate limit, an outage or challenge page,
no answer; networks/src/sharedTest and XLiveTest). The list goes to the file
GITHUB_STEP_SUMMARY names, else to standard output, and each inconclusive
probe is also a warning on the run's page, so a network that goes unread day
after day is seen. It never fails: the tests say what failed.
"""
import glob
import os
import sys
import xml.etree.ElementTree as ET

MARK = "LIVE inconclusive:"
ASSUMED = "Assumption failed: "
LONGEST = 400


def reports(root):
    """Every JUnit report under [root]'s modules, parsed."""
    pattern = os.path.join(root, "**", "build", "test-results", "*", "TEST-*.xml")
    for path in sorted(glob.glob(pattern, recursive=True)):
        try:
            yield ET.parse(path).getroot()
        except ET.ParseError as error:
            print(f"live_summary: {path} could not be read: {error}", file=sys.stderr)


def reasons(element):
    """The inconclusive lines in [element]'s own system-out, the mark left off."""
    out = element.findtext("system-out") or ""
    return [line.strip()[len(MARK):].strip() for line in out.splitlines() if line.strip().startswith(MARK)]


def short(text):
    text = " ".join((text or "").split())
    return text if len(text) <= LONGEST else text[:LONGEST - 1] + "…"


def first_line(text):
    lines = (text or "").strip().splitlines()
    return lines[0] if lines else ""


def outcome(case):
    """("failed", why), ("skipped", why) or ("passed", None) for one test case."""
    for tag in ("failure", "error"):
        failed = case.find(tag)
        if failed is not None:
            return "failed", short(failed.get("message") or first_line(failed.text))
    skipped = case.find("skipped")
    if skipped is not None:
        why = (skipped.get("message") or first_line(skipped.text)).removeprefix(ASSUMED)
        return "skipped", short(why)
    return "passed", None


def summarize(root):
    """The probes of every report under [root]: counts, and the rows to list."""
    counts = {"passed": 0, "failed": 0, "skipped": 0}
    failed, inconclusive, partial = [], [], []
    for suite in reports(root):
        probe_class = suite.get("name", "").rsplit(".", 1)[-1]
        suite_reasons = reasons(suite)
        cases = list(suite.iter("testcase"))
        skipped_here = sum(1 for case in cases if case.find("skipped") is not None)
        for case in cases:
            name = f"{probe_class}.{case.get('name', '').removesuffix('[desktop]')}"
            state, why = outcome(case)
            counts[state] += 1
            # Gradle writes a suite's output once, unless asked for it per test: a suite's
            # reasons go to a skipped test whose report gives none of its own, or to its
            # tests that passed when none was skipped.
            own = reasons(case) or ([why] if why else [])
            logged = own or (suite_reasons if state == "skipped" or skipped_here == 0 else [])
            if state == "failed":
                failed.append((name, [why] if why else []))
            elif state == "skipped":
                inconclusive.append((name, [short(r) for r in logged] or ["no reason logged"]))
            elif logged:
                partial.append((name, [short(r) for r in logged]))
    return counts, failed, inconclusive, partial


def markdown(counts, failed, inconclusive, partial):
    total = sum(counts.values())
    if total == 0:
        return "## Live probes\n\nNo test reports were found: the probes did not run.\n"
    lines = [
        "## Live probes",
        "",
        f"{total} probes: {counts['passed']} passed, {counts['failed']} failed, "
        f"{counts['skipped']} inconclusive or skipped.",
    ]
    for title, rows in (
        ("Failed", failed),
        ("Inconclusive: the network did not serve the read, so the probe was skipped", inconclusive),
        ("Passed with a part unread", partial),
    ):
        if rows:
            lines += ["", f"### {title}", ""]
            for name, whys in rows:
                lines.append(f"- `{name}`")
                lines += [f"  - {why}" for why in whys]
    return "\n".join(lines) + "\n"


def command_data(text):
    """[text] as a workflow command's message may carry it."""
    return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def main(argv):
    root = argv[1] if len(argv) > 1 else "."
    counts, failed, inconclusive, partial = summarize(root)
    text = markdown(counts, failed, inconclusive, partial)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write(text)
        for title, rows in (("Live probe inconclusive", inconclusive), ("Live probe read in part", partial)):
            for name, whys in rows:
                print(f"::warning title={title}::{command_data(name + ': ' + '; '.join(whys))}")
    else:
        sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
