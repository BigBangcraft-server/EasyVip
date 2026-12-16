"""Check the two Central VIP ZIPs built for release. Run on trusted local build outputs."""

import argparse
import io
import json
from pathlib import Path
from zipfile import BadZipFile, ZipFile


ADDONS = "bigminecraftaddons"
SERVER_ONLY = {"easyvip", "bigbangessentials"}
ROOT = "com/pedrodalben/bigminecraftaddons/"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_addons(jar):
    for name in jar.namelist():
        path = name.lower()
        require(not path.endswith((".jar", ".zip", ".toml", ".env", ".pem", ".key", ".sql",
                                   "vip-central.json", "vip-menus.json", "services/easyvip.json", "kits.json")), f"Arquivo indevido no Addons — {name}")
        if name.endswith(".class"):
            require(name.startswith(ROOT), f"Classe externa no Addons — {name}")
            code = jar.read(name)
            require(b"br/com/pedrodalben/easyvip/" not in code and
                    b"br.com.pedrodalben.easyvip." not in code,
                    f"Dependência do EasyVip no Addons — {name}")
    require(b"vip_action_v3" in jar.read(ROOT + "menu/VipWire.class")
            and b"vip_tab_v1" in jar.read(ROOT + "menu/VipWire$Tab.class")
            and b"vip_layout" in jar.read(ROOT + "menu/ServiceMenu.class"), "Protocolo incompatível")
    require(b"https://bigbangcraft.com.br/api/v1/minecraft/vip/display" in
            jar.read(ROOT + "client/screen/VipPrivateView.class"), "URL de apresentação incorreta")


def inspect_package(path, server):
    expected = {ADDONS} | (SERVER_ONLY if server else set())
    found = {}
    with ZipFile(path) as package:
        for entry in package.infolist():
            name = entry.filename
            require(name.startswith("mods/") and name.count("/") == 1 and "\\" not in name
                    and name.endswith(".jar"), f"Entrada inesperada — {name}")
            data = package.read(entry)
            with ZipFile(io.BytesIO(data)) as jar:
                require(len(set(jar.namelist())) == len(jar.namelist()), f"Entradas duplicadas em {name}")
                manifest = json.loads(jar.read("fabric.mod.json"))
                mod = manifest["id"]
                require(mod in expected and mod not in found, f"Mod indevido ou repetido em {path} — {mod}")
                if mod == ADDONS:
                    require(manifest.get("environment", "*") == "*", "Addons precisa funcionar nos dois lados")
                    if not server:
                        check_addons(jar)
                else:
                    require(manifest.get("environment") == "server", f"{mod} precisa ser exclusivo do servidor")
                if mod == "easyvip":
                    require(json.loads(jar.read("vip-menus.json"))["schema"] == 1
                            and b"listenV3" in jar.read("br/com/pedrodalben/easyvip/fabric/VipCentral.class"),
                            "EasyVip incompatível com a configuração de menus")
                found[mod] = data
    require(set(found) == expected, f"Mods ausentes em {path} — {sorted(expected - set(found))}")
    return found[ADDONS]


def verify(client, server):
    require(inspect_package(client, False) == inspect_package(server, True),
            "Os JARs do Addons são diferentes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cliente", type=Path)
    parser.add_argument("servidor", type=Path)
    args = parser.parse_args()
    try:
        verify(args.cliente, args.servidor)
    except (BadZipFile, OSError, ValueError, KeyError) as error:
        parser.exit(1, f"Falha na distribuição — {error}\n")
    print("OK — Cliente contém só o Addons. Versões idênticas. EasyVip e Essentials exclusivos do servidor.")
