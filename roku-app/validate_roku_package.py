#!/usr/bin/env python3
"""Validate sideloadable LootStream Roku channel ZIP package."""

import os
import re
import sys
import zipfile
import xml.etree.ElementTree as ET


def validate_roku_zip(zip_path: str) -> None:
    if not os.path.isfile(zip_path):
        raise AssertionError(f"Roku package not found: {zip_path}")
    if os.path.getsize(zip_path) < 1024:
        raise AssertionError(f"Roku package is unexpectedly small: {zip_path}")

    with zipfile.ZipFile(zip_path, "r") as zf:
        bad = zf.testzip()
        if bad is not None:
            raise AssertionError(f"Corrupted ZIP entry: {bad}")

        names = set(zf.namelist())
        for required in ("manifest", "source/main.brs", "source/NetworkUtils.brs"):
            if required not in names:
                raise AssertionError(f"Missing required entry in ZIP: {required}")

        manifest = zf.read("manifest").decode("utf-8")
        for line in manifest.splitlines():
            if "=pkg:/" in line:
                rel = line.split("=pkg:/", 1)[1].strip()
                if rel not in names:
                    raise AssertionError(f"Missing manifest asset in ZIP: {rel}")

        comp_funcs = {}
        for entry in sorted(names):
            if not entry.endswith(".xml"):
                continue
            root = ET.fromstring(zf.read(entry))
            comp_name = root.attrib.get("name")
            if not comp_name:
                raise AssertionError(f"Missing component name attribute in {entry}")

            funcs = set()
            iface = root.find("interface")
            if iface is not None:
                for fn in iface.findall("function"):
                    funcs.add(fn.attrib["name"])
            comp_funcs[comp_name] = funcs

            ids = {el.attrib["id"] for el in root.iter() if "id" in el.attrib}

            for sc in root.findall("script"):
                uri = sc.attrib.get("uri", "")
                if not uri.startswith("pkg:/"):
                    raise AssertionError(f"Invalid script uri '{uri}' in {entry}")
                rel = uri[len("pkg:/"):]
                if rel not in names:
                    raise AssertionError(f"Missing script '{rel}' referenced by {entry}")
                if rel.startswith("components/"):
                    src = zf.read(rel).decode("utf-8")
                    for match in re.finditer(r'findNode\("([^"]+)"\)', src):
                        nid = match.group(1)
                        if nid not in ids:
                            raise AssertionError(f"Missing node id='{nid}' in {entry} (used by {rel})")

            for el in root.iter():
                for attr in ("uri", "failedBitmapUri"):
                    val = el.attrib.get(attr, "")
                    if val.startswith("pkg:/"):
                        rel = val[len("pkg:/"):]
                        if rel not in names:
                            raise AssertionError(f"Missing asset '{rel}' referenced by {entry}")

        main_brs = zf.read("components/MainScene.brs").decode("utf-8")
        field_to_comp = {
            "connectScreen": "ConnectScreen",
            "homeScreen": "HomeBrowseScreen",
            "detailOverlay": "MediaDetailOverlay",
            "playerScreen": "PlayerScreen",
        }
        for match in re.finditer(r'm\.([a-zA-Z0-9_]+)\.callFunc\("([^"]+)"', main_brs):
            fld, fn = match.group(1), match.group(2)
            comp = field_to_comp.get(fld)
            if not comp or fn not in comp_funcs.get(comp, set()):
                raise AssertionError(f"Undeclared callFunc target {comp}.{fn}")

        net_utils = zf.read("source/NetworkUtils.brs").decode("utf-8")
        for marker in ("LsIsTailscaleIp", ".ts.net", "LsIsPrivateLanIp", "LsValidateLocalHostUrl"):
            if marker not in net_utils:
                raise AssertionError(f"Missing local-only validation guard '{marker}' in NetworkUtils.brs")

        print(f"Validated {zip_path} ({len(names)} entries) — all checks passed.")


if __name__ == "__main__":
    target = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "LootStream-Roku.zip")
    validate_roku_zip(target)
