#!/usr/bin/env python3
"""
Regenerate src/main/resources/fc_api_signatures.txt from a fcmd repository checkout.

Usage:
    python3 scripts/generate_fc_api_signatures.py <path-to-fcmd>

This reads fc_api.lst from the fcmd repo to determine the ordinal order of FC API
functions, then cross-references the existing fc_api_signatures.txt to preserve
type signatures.  Any function missing from the current signatures file is flagged
so the user can add it manually.
"""

import os
import re
import sys


def read_api_lst(fcmd_path):
    """Read fc_api.lst and return the ordered list of function names (blank lines skipped)."""
    lst_path = os.path.join(fcmd_path, "fc_api.lst")
    if not os.path.exists(lst_path):
        print(f"error: {lst_path} not found", file=sys.stderr)
        sys.exit(1)
    names = []
    with open(lst_path) as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#"):
                names.append(line)
    return names


def read_existing_signatures(path):
    """Read the current fc_api_signatures.txt and return:
       - header_lines: comment lines before the first entry
       - sig_map: dict mapping function name -> (ordinal, full_line)
       - trailing_lines: comment/data lines after the main list (e.g. test-only entries)
    """
    header_lines = []
    sig_map = {}
    trailing_lines = []
    in_header = True
    in_trailing = False

    if not os.path.exists(path):
        return header_lines, sig_map, trailing_lines

    with open(path) as f:
        for line in f:
            stripped = line.strip()
            if not stripped:
                if in_header:
                    header_lines.append(line)
                else:
                    trailing_lines.append(line)
                continue

            if in_header and stripped.startswith("#"):
                header_lines.append(line)
                continue

            in_header = False

            # Try to parse as "<ordinal> <return_type> <name>(<params>)"
            # The first '(' in the line (after the ordinal) starts the parameter list.
            # Everything between the ordinal and that '(' is the return type + function name.
            # The function name is the last word before '('.
            paren_pos = stripped.find("(")
            if paren_pos > 0:
                prefix = stripped[:paren_pos].strip()
                ordinal_end = prefix.find(" ")
                if ordinal_end > 0:
                    try:
                        ordinal = int(prefix[:ordinal_end])
                        # Everything after ordinal is return type + function name
                        rest = prefix[ordinal_end:].strip()
                        # Function name is the last word in rest
                        func_parts = rest.split()
                        name = func_parts[-1]
                        sig_map[name] = (ordinal, line)
                        in_trailing = False
                        continue
                    except ValueError:
                        pass

            # Test-only entries or other non-standard lines
            trailing_lines.append(line)
            in_trailing = not stripped.startswith("#")

    return header_lines, sig_map, trailing_lines


def main():
    if len(sys.argv) != 2:
        print(f"Usage: {sys.argv[0]} <path-to-fcmd>", file=sys.stderr)
        sys.exit(1)

    fcmd_path = sys.argv[1]

    # Read ordered list from fc_api.lst
    api_names = read_api_lst(fcmd_path)

    # Read existing signatures
    sigs_path = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
        "src/main/resources/fc_api_signatures.txt",
    )
    header_lines, sig_map, trailing_lines = read_existing_signatures(sigs_path)

    # Rebuild the output
    out = []
    out.extend(header_lines)

    missing = []
    for ordinal, name in enumerate(api_names):
        if name in sig_map:
            # Reuse existing signature line with corrected ordinal
            old_ordinal, old_line = sig_map[name]
            m = re.match(r"(\d+)(\s+.*)", old_line)
            if m:
                out.append(f"{ordinal}{m.group(2)}\n")
            else:
                out.append(old_line.rstrip("\n") + "\n")
        else:
            missing.append(name)
            out.append(f"# {ordinal} UNSUPPORTED <type> {name}(<params>) -- TODO: fill in signature\n")

    # Append trailing lines (blank lines, comments)
    for line in trailing_lines:
        out.append(line)

    # Append any orphaned entries (e.g. test-only eight_args at ordinal 200)
    orphans = sorted(
        [(o, n, l) for n, (o, l) in sig_map.items() if n not in api_names],
        key=lambda x: x[0],
    )
    if orphans:
        if out and out[-1].strip():
            out.append("\n")
        for ordinal, name, line in orphans:
            m = re.match(r"(\d+)(\s+.*)", line)
            if m:
                out.append(f"{ordinal}{m.group(2)}\n")
            else:
                out.append(line.rstrip("\n") + "\n")

    # Write output
    with open(sigs_path, "w") as f:
        f.writelines(out)

    print(f"Wrote {sigs_path}")
    print(f"  {len(api_names)} functions from fc_api.lst")

    if missing:
        print(f"  WARNING: {len(missing)} function(s) missing from current signatures, "
              f"marked with UNSUPPORTED:")
        for n in missing:
            print(f"    - {n}")
        print("  Edit the file to fill in the correct return type and parameter types.")

    if orphans:
        orphan_names = [n for _, n, _ in orphans]
        print(f"  INFO: {len(orphan_names)} function(s) in current signatures but not in fc_api.lst "
              f"(orphaned test entries or removed APIs, preserved in output):")
        for n in orphan_names:
            print(f"    - {n}")


if __name__ == "__main__":
    main()
