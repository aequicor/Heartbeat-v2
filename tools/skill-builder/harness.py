"""Offline acceptance harness for the desktop Skill Builder. Never starts the app or an engine."""

import argparse
import json
import re
import sys
from pathlib import Path

CATALOG = Path(__file__).with_name("scenarios.json")
FIGMA = "https://www.figma.com/design/ivLmgulIBIkMzOw8sgvKxj/Aurora-DS?node-id="
CRITERIA = [f"A{i}" for i in range(1, 16)]
MISSING = "<unobserved>"


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("Duplicate JSON key")
        result[key] = value
    return result


def reject_constant(_):
    raise ValueError("Non-finite JSON number")


def read_json(path):
    with path.open(encoding="utf-8-sig") as stream:
        data = json.load(stream, object_pairs_hook=unique_object, parse_constant=reject_constant)
    if not isinstance(data, dict) or data.get("spec") != "v6" or not isinstance(data.get("cases"), dict):
        raise ValueError("Expected a v6 document with a cases object")
    return data


def load_catalog():
    data = read_json(CATALOG)
    frames = data["frames"]
    for node in frames.values():
        if not re.fullmatch(r"\d+-\d+", node):
            raise ValueError(f"Invalid Figma node {node}")
    criteria = set()
    referenced = set()
    for name, case in data["cases"].items():
        criterion, _, suffix = name.partition(".")
        criteria.add(criterion)
        if not suffix or not case["steps"].strip() or not case["frames"]:
            raise ValueError(f"Incomplete scenario {name}")
        referenced.update(case["frames"])
        expected = case["expect"]
        if not isinstance(expected, dict) or not expected or MISSING in expected.values():
            raise ValueError(f"Invalid expectations for {name}")
    if criteria != set(CRITERIA) or referenced != set(frames):
        raise ValueError("Check coverage of A1–A15 and Figma frame references")
    return data


def template(cases):
    return {
        "spec": "v6",
        "cases": {
            name: {key: MISSING for key in case["expect"]}
            for name, case in cases.items()
        },
    }


def matches(expected, actual):
    # Python considers True == 1, even inside lists. Keep JSON booleans distinct.
    if isinstance(expected, list):
        return (
            isinstance(actual, list)
            and len(expected) == len(actual)
            and all(matches(x, y) for x, y in zip(expected, actual))
        )
    if type(expected) in (float, int):
        return type(actual) in (float, int) and expected == actual
    return type(expected) is type(actual) and expected == actual


def check(cases, actual):
    # Never print captured data. Even an invalid report may contain private inputs.
    failures = 0
    if actual.keys() - cases.keys():
        print("Unexpected cases outside the selected scope")
        failures += 1
    for name, case in cases.items():
        row = actual.get(name)
        if not isinstance(row, dict):
            print(f"{name}: missing or invalid observations")
            failures += 1
            continue
        expected = case["expect"]
        if row.keys() - expected.keys():
            print(f"{name}: unexpected fields")
            failures += 1
        for key, value in expected.items():
            observed = row.get(key, MISSING)
            if not matches(value, observed):
                reason = "missing" if observed == MISSING else "mismatch"
                print(f"{name}.{key}: {reason}")
                failures += 1
    print(f"Compared {len(cases)} scenarios, {failures} problems. No gate status assigned.")
    return int(failures != 0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--only", metavar="ID", help="one criterion or scenario, e.g. A5 or A5.order")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--template", type=Path, help="create a blank observations file")
    mode.add_argument("--check", type=Path, help="compare observations for the selected scope")
    mode.add_argument("--show", action="store_true", help="print steps, expected observations and Figma links")
    args = parser.parse_args()
    try:
        catalog = load_catalog()
        cases = {
            name: case for name, case in catalog["cases"].items()
            if args.only is None or args.only in (name, name.partition(".")[0])
        }
        if not cases:
            parser.error("Unknown criterion or scenario")
        if args.check:
            return check(cases, read_json(args.check)["cases"])
        if args.template:
            with args.template.open("x", encoding="utf-8") as stream:
                json.dump(template(cases), stream, ensure_ascii=False, indent=2)
                stream.write("\n")
            print(f"Created blank template for {len(cases)} scenarios. No observations recorded.")
        elif args.show:
            for name, case in cases.items():
                print(name, case["steps"])
                for frame in case["frames"]:
                    print(f"  {frame}  {FIGMA}{catalog['frames'][frame]}")
                print(json.dumps(case["expect"], ensure_ascii=False, indent=2))
        else:
            print(f"Desktop v6 | {len(cases)} scenarios | catalog only, no feature checks run")
            print("\n".join(cases))
    except (OSError, KeyError, ValueError) as error:
        parser.error(str(error))
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
