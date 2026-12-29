#!/usr/bin/env python3
import argparse
import bsdiff4

def main():
    parser = argparse.ArgumentParser(description="Create a bsdiff patch between two APKs")
    parser.add_argument("old_apk", help="Path to the old APK")
    parser.add_argument("new_apk", help="Path to the new APK")
    parser.add_argument("output", help="Output patch file path")
    args = parser.parse_args()

    with open(args.old_apk, "rb") as f:
        old = f.read()
    with open(args.new_apk, "rb") as f:
        new = f.read()

    patch = bsdiff4.diff(old, new)
    with open(args.output, "wb") as f:
        f.write(patch)

    print(f"Patch written to {args.output}")
    print(f"  old: {len(old)} bytes, new: {len(new)} bytes, patch: {len(patch)} bytes")

if __name__ == "__main__":
    main()
