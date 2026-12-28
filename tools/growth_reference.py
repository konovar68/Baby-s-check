"""Generate offline 3rd, 50th and 97th percentile points from the WHO Child Growth Standards.
Usage from repo root: python3 tools/growth_reference.py path/to/anthro/data-raw/growthstandards
Source: https://github.com/WorldHealthOrganization/anthro/tree/b776d8a12b1c97369c748b561159fd2ec4f4db58/data-raw/growthstandards
The two files use daily age, sex (1 boys, 2 girls) and LMS parameters.
"""
import csv
import sys
from pathlib import Path
from statistics import NormalDist

dest = Path("app/src/main/assets/growth")
dest.mkdir(exist_ok=True, parents=True)
for source, measure in [("lenanthro", "height"), ("weianthro", "weight")]:
    with (Path(sys.argv[1]) / (source + ".txt")).open() as f:
        rows = list(csv.DictReader(f, delimiter="\t"))
    for sex, suffix in [("1", "boy"), ("2", "girl")]:
        result = []
        for row in rows:
            if row["sex"] != sex:
                continue
            assert int(row["age"]) == len(result)
            power, median, spread = (float(row[k]) for k in ("l", "m", "s"))
            assert power != 0
            values = [median * (1 + power * spread * NormalDist().inv_cdf(p)) ** (1 / power)
                      for p in (0.03, 0.50, 0.97)]
            assert 0 < values[0] < values[1] < values[2]
            result.append(",".join(f"{n:.3f}" for n in values))
        assert len(result) == 1827
        (dest / f"{measure}-{suffix}.csv").write_text("\n".join(result) + "\n")
