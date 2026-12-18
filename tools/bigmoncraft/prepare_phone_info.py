#!/usr/bin/env python3
"""Prepare the VIP introduction page without changing other phone menus."""
import argparse
import json
from pathlib import Path

BENEFITS = {
    "vip_mare_info": ("Maré", "30 homes; +20 chunks protegidos e +3 carregadores enquanto houver alguém da equipe online."),
    "vip_mare_comandos": ("Maré · comandos", "/craft, /nv, /hat; /feed, /pokeheal e /back a cada 30 min; +2 anúncios de Pokémon."),
    "vip_farol_info": ("Farol", "100 homes; +40 chunks e +10 carregadores online. Inclui os benefícios do Maré."),
    "vip_farol_comandos": ("Farol · comandos", "Espera de 15 min; baú próprio, bigorna, cortador; /pc (10 min), 2 reparos/dia e +5 anúncios."),
    "vip_aurora_info": ("Aurora", "1.000 homes; +100 chunks e +20 carregadores online. Inclui os benefícios do Farol."),
    "vip_aurora_comandos": ("Aurora · comandos", "Espera de 5 min; /pc (2 min), 5 reparos/dia, +10 anúncios; /fly, ferraria, rebolo, tear e cartografia."),
}


def prepare(data):
    pages = [p for p in data["pages"] if p.get("id") == "bigminecraftaddons:info_vip"]
    if len(pages) != 1: raise ValueError("Página VIP ausente ou duplicada")
    page = pages[0]
    entries = page["elements"]
    if len({e["id"] for e in entries}) != len(entries): raise ValueError("Identificadores duplicados")
    if sum(e.get("id") == "open" and e.get("command") == "vips" for e in entries) != 1:
        raise ValueError("Ação da Central VIP não encontrada")
    how = [e for e in entries if e.get("id") == "how" and e.get("kind") == "text"]
    if len(how) != 1: raise ValueError("Orientação de navegação não encontrada")
    how[0]["value"] = "Use Próximo e Anterior para navegar. Bônus de chunks e carregadores somam entre VIPs ativos."
    entries = [e for e in entries if e.get("id") not in BENEFITS]
    index = next(i for i, e in enumerate(entries) if e.get("id") == "open")
    for offset, (key, (label, value)) in enumerate(BENEFITS.items()):
        if len(value) > 110: raise ValueError("Texto longo demais para navegação por cartões")
        entries.insert(index + offset, {"id": key, "kind": "text", "label": label, "value": value})
    page["elements"] = entries
    return data


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    if args.destination.exists() or args.source.resolve() == args.destination.resolve():
        parser.error("Use um arquivo novo para a configuração preparada")
    data = prepare(json.loads(args.source.read_text(encoding="utf-8")))
    args.destination.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Resumo VIP preparado sem alterar outras páginas.")


if __name__ == "__main__":
    main()
