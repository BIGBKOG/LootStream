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

        net_utils = zf.read("source/NetworkUtils.brs").decode("utf-8")
        for marker in ("LsIsTailscaleIp", ".ts.net", "LsIsPrivateLanIp", "LsValidateLocalHostUrl", "LsAsString", "LsToInt", "LsJoin"):
            if marker not in net_utils:
                raise AssertionError(f"Missing helper or guard '{marker}' in NetworkUtils.brs")

        net_defined_funcs = set(re.findall(r"(?im)^(?:sub|function)\s+([a-zA-Z0-9_]+)\s*\(", net_utils))

        reserved_words = {
            "and", "box", "createobject", "dim", "each", "else", "elseif", "end",
            "endfunction", "endif", "endsub", "endwhile", "eval", "exit", "exitwhile",
            "false", "for", "function", "getglobalaa", "getlastruncompileerror",
            "getlastrunruntimeerror", "goto", "if", "in", "invalid", "let", "line_num",
            "m", "next", "not", "objfun", "or", "pos", "print", "rem", "return", "run",
            "step", "stop", "sub", "tab", "then", "to", "true", "type", "val", "while",
        }
        valid_sg_field_types = {
            "int", "integer", "float", "boolean", "bool", "string", "str", "uri",
            "color", "time", "node", "assocarray", "array", "rect2d", "vector2d",
            "font", "intarray", "floatarray", "boolarray", "booleanarray",
            "stringarray", "strarray", "uriarray", "colorarray", "timearray",
            "nodearray", "rect2darray", "vector2darray",
        }

        # Check all BrightScript files for fatal syntax/runtime pitfalls
        for entry in sorted(names):
            if not entry.endswith(".brs"):
                continue
            src = zf.read(entry).decode("utf-8")
            for i, line in enumerate(src.splitlines(), start=1):
                clean = re.sub(r'"[^"]*"', '""', line).split("'")[0]
                stripped = clean.strip()
                if not stripped:
                    continue
                m_assign = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)\s*=", stripped)
                if m_assign and m_assign.group(1).lower() in reserved_words:
                    raise AssertionError(
                        f"Reserved word '{m_assign.group(1)}' assigned at {entry}:{i}: {stripped}"
                    )
                if re.search(r"\.Join\s*\(", clean, flags=re.IGNORECASE):
                    raise AssertionError(f"Unsupported roArray.Join() call at {entry}:{i}; use LsJoin()")
                if re.search(r"\.Lookup\([^)]+\)\.ToStr\s*\(", clean, flags=re.IGNORECASE):
                    raise AssertionError(f"Unsafe .Lookup(...).ToStr() at {entry}:{i}; use LsAsString()")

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
                for fld in iface.findall("field"):
                    ftype = fld.attrib.get("type", "").lower()
                    if ftype not in valid_sg_field_types:
                        raise AssertionError(
                            f"Invalid SceneGraph <field type='{ftype}'> on '{fld.attrib.get('id')}' in {entry}"
                        )
                for fn in iface.findall("function"):
                    funcs.add(fn.attrib["name"])
            comp_funcs[comp_name] = funcs

            ids = {el.attrib["id"] for el in root.iter() if "id" in el.attrib}

            # Check known invalid SceneGraph XML attributes
            for el in root.iter():
                if el.tag == "ButtonGroup" and "buttonHeight" in el.attrib:
                    raise AssertionError(f"Invalid ButtonGroup attribute 'buttonHeight' in {entry}")
                if el.tag == "RowList":
                    if "rowLabelFont" in el.attrib and el.attrib["rowLabelFont"].startswith("font:"):
                        raise AssertionError(f"Invalid string RowList.rowLabelFont in {entry}; configure Font node in BrightScript")
                    if el.attrib.get("focusBitmapUri") == "":
                        raise AssertionError(f"Empty focusBitmapUri on RowList in {entry}; use drawFocusFeedback='false'")

            script_uris = []
            for sc in root.findall("script"):
                uri = sc.attrib.get("uri", "")
                if not uri.startswith("pkg:/"):
                    raise AssertionError(f"Invalid script uri '{uri}' in {entry}")
                rel = uri[len("pkg:/"):]
                if rel not in names:
                    raise AssertionError(f"Missing script '{rel}' referenced by {entry}")
                script_uris.append(rel)
                if rel.startswith("components/"):
                    src = zf.read(rel).decode("utf-8")
                    for match in re.finditer(r'findNode\("([^"]+)"\)', src):
                        nid = match.group(1)
                        if nid not in ids:
                            raise AssertionError(f"Missing node id='{nid}' in {entry} (used by {rel})")

                    # Ensure any Ls* helpers called in this component script are included via NetworkUtils.brs
                    local_defs = set(re.findall(r"(?im)^(?:sub|function)\s+([a-zA-Z0-9_]+)\s*\(", src))
                    has_net_utils = "source/NetworkUtils.brs" in script_uris
                    for call_match in re.finditer(r"\b(Ls[A-Z][a-zA-Z0-9_]*)\s*\(", src):
                        fn_name = call_match.group(1)
                        if fn_name not in local_defs:
                            if not has_net_utils or fn_name not in net_defined_funcs:
                                raise AssertionError(
                                    f"Undefined helper '{fn_name}' called in {rel}; missing NetworkUtils.brs include in {entry}"
                                )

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
            "gameScreen": "GameScreen",
        }
        for match in re.finditer(r'm\.([a-zA-Z0-9_]+)\.callFunc\("([^"]+)"', main_brs):
            fld, fn = match.group(1), match.group(2)
            comp = field_to_comp.get(fld)
            if not comp or fn not in comp_funcs.get(comp, set()):
                raise AssertionError(f"Undeclared callFunc target {comp}.{fn}")

        print(f"Validated {zip_path} ({len(names)} entries) — all checks passed.")


if __name__ == "__main__":
    target = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "LootStream-Roku.zip")
    validate_roku_zip(target)
