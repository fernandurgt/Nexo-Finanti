#!/usr/bin/env python3
"""Require the PostgreSQL-backed financial integration suite to execute cleanly."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path


REPORT = Path("target/surefire-reports/TEST-com.nexofinanti.core.FinancialCoreIntegrationTest.xml")
SUITE = "com.nexofinanti.core.FinancialCoreIntegrationTest"
MINIMUM_TESTS = 10


def main() -> int:
    if not REPORT.is_file():
        print(f"FAIL: required Surefire report is missing: {REPORT}", file=sys.stderr)
        return 1
    try:
        root = ET.parse(REPORT).getroot()
    except ET.ParseError as error:
        print(f"FAIL: invalid Surefire XML report {REPORT}: {error}", file=sys.stderr)
        return 1
    if root.tag != "testsuite" or root.get("name") != SUITE:
        print(f"FAIL: unexpected Surefire report suite: {root.get('name')!r}", file=sys.stderr)
        return 1

    totals = {name: int(root.get(name, "0")) for name in ("tests", "skipped", "failures", "errors")}
    print("PostgreSQL integration report: " + ", ".join(f"{name}={value}" for name, value in totals.items()))
    issues = []
    if totals["tests"] < MINIMUM_TESTS:
        issues.append(f"expected at least {MINIMUM_TESTS} tests")
    for name in ("skipped", "failures", "errors"):
        if totals[name] != 0:
            issues.append(f"{name} must be zero")
    if issues:
        print("FAIL: " + "; ".join(issues), file=sys.stderr)
        return 1
    print("PASS: PostgreSQL integration tests executed without skips or errors")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
