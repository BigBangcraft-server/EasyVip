#!/usr/bin/env python3
"""Replace the tested VIP central and phone bridge in an installed Fabric JAR.

This is for an installation with concurrent, locally compiled payment changes:
the compiled candidate must match every other installed class byte for byte.
All installed resources and other classes are retained exactly.
"""
import argparse
from pathlib import Path
from zipfile import ZipFile

REPLACED = {"br/com/pedrodalben/easyvip/fabric/VipCentral.class",
            "br/com/pedrodalben/easyvip/fabric/PhoneBridge.class"}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("installed", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.output.exists() or args.output.resolve() in (args.installed.resolve(), args.candidate.resolve()):
        parser.error("A saída deve ser um arquivo novo")
    with ZipFile(args.installed) as installed, ZipFile(args.candidate) as candidate:
        original = {n for n in installed.namelist() if n.endswith(".class")}
        compiled = {n for n in candidate.namelist() if n.endswith(".class")}
        if original != compiled or not REPLACED.issubset(original):
            raise ValueError("As classes do JAR candidato não correspondem à instalação")
        different = [n for n in original if n not in REPLACED and installed.read(n) != candidate.read(n)]
        if different:
            raise ValueError("A instalação mudou fora da Central: " + ", ".join(sorted(different)))
        with ZipFile(args.output, "x") as result:
            for entry in installed.infolist():
                result.writestr(entry, candidate.read(entry.filename) if entry.filename in REPLACED else installed.read(entry))
    print("JAR preparado preservando as classes e recursos já instalados.")


if __name__ == "__main__":
    main()
