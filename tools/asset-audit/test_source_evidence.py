"""Unit tests for source_evidence.make_label (stdlib only).

Run from the repository root:

    python3 -B -m unittest discover -s tools/asset-audit -p 'test_*.py'
"""
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))

from source_evidence import make_label  # noqa: E402

PROVENANCE = Path(__file__).resolve().parents[2] / "docs/asset-completeness-source-provenance.json"


class MakeLabelTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        base = Path(tmp.name).resolve()
        self.root = base / "repo"
        self.client = base / "client" / "data"
        self.map_dir = base / "maps"
        self.other = base / "other"
        for d in (self.root / "web/assets/items", self.client / "sub", self.map_dir, self.other):
            d.mkdir(parents=True)
        self.item_map = self.map_dir / "items.tsv"
        for f in (self.root / "web/assets/items/a.afs", self.client / "data.gsl",
                  self.client / "sub/x.dat", self.item_map, self.other / "z.bin"):
            f.write_bytes(b"x")

    def label(self, path):
        return make_label(path, self.root, self.client, self.item_map)

    def test_repo_relative(self):
        self.assertEqual("web/assets/items/a.afs", self.label(self.root / "web/assets/items/a.afs"))

    def test_client_data(self):
        self.assertEqual("<client-data>/data.gsl", self.label(self.client / "data.gsl"))
        self.assertEqual("<client-data>/sub/x.dat", self.label(self.client / "sub/x.dat"))

    def test_item_map(self):
        self.assertEqual("<item-map>/items.tsv", self.label(self.item_map))

    def test_external(self):
        self.assertEqual("<external>/z.bin", self.label(self.other / "z.bin"))

    def test_dotdot_resolves(self):
        self.assertEqual("<client-data>/data.gsl", self.label(self.client / "sub/../data.gsl"))

    def test_symlink_resolves_to_target(self):
        link_in_repo = self.root / "link.gsl"
        link_in_repo.symlink_to(self.client / "data.gsl")
        self.assertEqual("<client-data>/data.gsl", self.label(link_in_repo))
        link_in_client = self.client / "escape.bin"
        link_in_client.symlink_to(self.other / "z.bin")
        self.assertEqual("<external>/z.bin", self.label(link_in_client))

    def test_no_absolute_path_leaks(self):
        paths = [self.root / "web/assets/items/a.afs", self.client / "data.gsl", self.client / "sub/x.dat",
                 self.item_map, self.other / "z.bin"]
        for p in paths:
            label = self.label(p)
            self.assertFalse(label.startswith("/"), label)
            self.assertNotIn(str(self.root.parent), label)

    def test_checked_in_provenance_has_no_absolute_paths(self):
        data = json.loads(PROVENANCE.read_text())
        for key in data["inputs"]:
            self.assertFalse(key.startswith("/") or ":" in key.split("/")[0].replace("<client-data>", "").replace("<item-map>", "").replace("<external>", ""), key)
            self.assertNotIn("/Users/", key)


if __name__ == "__main__":
    unittest.main()
