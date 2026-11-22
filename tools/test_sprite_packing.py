"""Exercise metadata precedence and file invalidation through the Gradle packing task."""

import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory


def test_packing():
    repo = Path(__file__).resolve().parents[1]
    with TemporaryDirectory(prefix="sprite-packing-") as directory:
        fixture = Path(directory)
        sprites = fixture / "sprites"
        sprites.mkdir()
        output = fixture / "packed"
        for sprite_id in ("0001", "0001-sky", "0001-other", "0002"):
            (sprites / f"{sprite_id}.png").touch()

        # Redirect the production task's output away from the APK build.
        init = fixture / "test.gradle"
        init.write_text("""
gradle.projectsEvaluated {
    def feature = gradle.rootProject.project(':feature-pet')
    feature.tasks.named('packSprites') {
        output.set(feature.file(feature.property('packingTestOutput')))
    }
}
""", encoding="utf-8")

        def pack(*options):
            subprocess.run([
                str(repo / "gradlew"), "--offline", "-I", str(init),
                f"-PspriteDir={sprites}", f"-PpackingTestOutput={output}",
                *options, ":feature-pet:packSprites",
            ], cwd=repo, check=True)
            index = json.loads((output / "sprites/index.json").read_text(encoding="utf-8"))
            return {entry["id"]: entry for entry in index["sprites"]}

        labels = fixture / "creatures.json"
        labels.write_text(json.dumps({
            "1": {"label": "Leaf", "labelDe": "Blatt", "types": ["grass"]},
            "0001-sky": {"label": "Cloud", "types": ["flying", "grass"]},
            "0001-other": {"types": []},
        }), encoding="utf-8")
        entries = pack()
        assert entries["0001"] == {
            "id": "0001", "v": 1, "label": "Leaf", "labelDe": "Blatt", "types": ["grass"],
        }
        assert entries["0001-sky"] == {
            "id": "0001-sky", "v": 1, "label": "Cloud", "labelDe": "Blatt",
            "types": ["flying", "grass"],
        }
        assert entries["0002"] == {"id": "0002", "v": 1}
        assert entries["0001-other"]["types"] == []

        labels.write_text('{"0001": {"label": "Fern"}}', encoding="utf-8")
        assert pack()["0001-sky"] == {"id": "0001-sky", "v": 1, "label": "Fern"}
        in_folder = sprites / "creatures.json"
        in_folder.write_text('{"1": {"labelDe": "Wolke"}}', encoding="utf-8")
        assert pack()["0001-sky"] == {"id": "0001-sky", "v": 1, "labelDe": "Wolke"}
        assert pack(f"-PlabelsFile={labels}")["0001-sky"]["label"] == "Fern"
        in_folder.unlink()
        labels.unlink()
        assert pack()["0001-sky"] == {"id": "0001-sky", "v": 1}


if __name__ == "__main__":
    test_packing()
