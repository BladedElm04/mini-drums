import sys, shutil
from pathlib import Path

source = Path(sys.argv[1])
dest = Path(sys.argv[2])
dest.mkdir(parents=True, exist_ok=True)
files = list(source.rglob("*.wav"))

# Match the named instrument, avoiding similarly named articulations.
rules = {
    "kick": lambda n: "kick" in n and "open" not in n,
    "snare": lambda n: "snare" in n and not any(x in n for x in ("rimshot", "edge", "side stick")),
    "tom_high": lambda n: "tom 14" in n,
    "tom_mid": lambda n: "tom 18" in n,
    "tom_floor": lambda n: "floor tom 22" in n,
    "hat_closed": lambda n: "closed hat" in n,
    "hat_open": lambda n: "open hat" in n,
    "crash": lambda n: "crash" in n and "sizzle" not in n,
    "ride": lambda n: "ride" in n and "bell" not in n and "sizzle" not in n,
    "side_stick": lambda n: "side stick" in n,
}
for output, matches in rules.items():
    candidates = [p for p in files if matches(p.name.lower())]
    if not candidates:
        raise SystemExit(f"Missing sample for {output}; check the downloaded archive.")
    hard = [p for p in candidates if "hard" in p.name.lower()]
    chosen = sorted(hard or candidates)[0]
    shutil.copy2(chosen, dest / f"{output}.wav")
    print(f"{output}: {chosen.name}")
