"""Exact short15 snapshots for historical tool checks, independent of production data."""

from pathlib import Path
import tarfile


def copy_historical_data(destination, names, *, profile="short15-release-v1"):
    archive = Path(__file__).with_name("fixtures") / f"{profile}.tar.gz"
    with tarfile.open(archive, "r:gz") as source:
        for name in names:
            with source.extractfile(f"data/{name}") as artifact:
                (destination / name).write_bytes(artifact.read())
