#!/usr/bin/env python3
"""Static Security & SBOM Audit for Zerek Yighin (UyghurAI)."""

import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SCAN_DIRS = [
    os.path.join(ROOT, "app", "src", "main"),
    os.path.join(ROOT, "app", "build.gradle.kts"),
    os.path.join(ROOT, "gradle", "libs.versions.toml"),
]

FORBIDDEN_PATTERNS = {
    "Chinese Cloud/RTC/AI": re.compile(
        r"(aliyuncs|alibabacloud|tencent|qcloud|baidu|bcebos|bytedance|volcengine|huaweicloud|agora\.io|zego|deepseek|qwen|tongyi|ernie|moonshot|minimax|chatglm|zhipu)",
        re.IGNORECASE,
    ),
    "Telemetry/Analytics": re.compile(
        r"(firebase-analytics|firebase-crashlytics|google\.firebase\.analytics|mixpanel|amplitude|segment\.com|appsflyer|adjust\.com|flurry)",
        re.IGNORECASE,
    ),
    "Prohibited Auth Fallbacks": re.compile(
        r"(signInAnonymously|signInWithEmailAndPassword)",
    ),
    "Dangerous Execution / Eval": re.compile(
        r"(Runtime\.getRuntime\(\)\.exec|ProcessBuilder|DexClassLoader|PathClassLoader|eval\()",
    ),
    "Hardcoded Secret Key": re.compile(
        r"(AIza[0-9A-Za-z\-_]{35}|sk-[0-9A-Za-z]{20,})",
    ),
    "Parameterless Firestore": re.compile(
        r"(FirebaseFirestore\.getInstance\(\s*\)|Firebase\.firestore\b)",
    ),
}


def iter_files():
    for path in SCAN_DIRS:
        if os.path.isfile(path):
            yield path
        elif os.path.isdir(path):
            for dirpath, _, filenames in os.walk(path):
                for name in filenames:
                    if name.endswith((".kt", ".java", ".xml", ".kts", ".toml")):
                        yield os.path.join(dirpath, name)


def main():
    findings = []
    scanned = 0
    for fpath in iter_files():
        scanned += 1
        with open(fpath, "r", encoding="utf-8", errors="ignore") as f:
            content = f.read()
        rel = os.path.relpath(fpath, ROOT)
        for label, regex in FORBIDDEN_PATTERNS.items():
            for m in regex.finditer(content):
                findings.append(f"[{label}] {rel}: matched '{m.group(0)}'")

    print(f"Scanned {scanned} source/config files.")
    if findings:
        for item in findings:
            print("FAIL:", item)
        sys.exit(1)
    print("PASS: 0 security policy violations, 0 Chinese APIs/models, 0 telemetry SDKs.")


if __name__ == "__main__":
    main()
