"""`compatibility/field-references.kdbx` -- entries whose fields point at other
entries with KeePass's `{REF:<wanted>@<searched>:<text>}` placeholders.

One `References` group holds a source entry and entries that cover the
resolver's cases: references by UUID and by title, a plain and a protected
target, a chain, a loop, and a reference to nothing. References by UUID need the
source's own UUID, so they are written after pykeepass has minted it.
"""

import hashlib
from pathlib import Path

from ._common import Generator, fixture_path, new_database, pykeepass, verify_keepassxc_lists_group

PASSWORD = "field-references"
GROUP_NAME = "References"
SOURCE = ("Source Login", "source-user", "SourceSecret1")
MISSING_REFERENCE = "{REF:P@I:00000000000000000000000000000001}"


def references(source_id: str) -> dict[str, tuple[str, str, str]]:
    """Title -> username, password, URL."""
    return {
        "By UUID": (f"{{REF:U@I:{source_id}}}", f"{{REF:P@I:{source_id}}}", f"{{REF:A@I:{source_id}}}"),
        "By Title": ("{REF:U@T:Source Login}", "{REF:P@T:Source Login}", "https://by-title.example.com"),
        "Chained": ("{REF:U@T:By UUID}", "{REF:P@T:By UUID}", "https://chained.example.com"),
        "Looping": ("{REF:U@T:Looping}", "LoopSecret1", "https://looping.example.com"),
        "Dangling": ("dangling-user", MISSING_REFERENCE, "https://dangling.example.com"),
        "Leaking": ("{REF:P@T:Source Login}", "LeakSecret1", "https://leaking.example.com"),
    }


def build(path: Path) -> None:
    kp = new_database(path, PASSWORD)
    group = kp.add_group(kp.root_group, GROUP_NAME)
    source = kp.add_entry(group, *SOURCE, url="https://source.example.com")
    for title, (username, password, url) in references(source.uuid.hex.upper()).items():
        kp.add_entry(group, title, username, password, url=url)
    kp.save()


def verify(path: Path, keepassxc_cli: str | None) -> None:
    kp = pykeepass.PyKeePass(str(path), password=PASSWORD)
    source = kp.find_entries(title=SOURCE[0], first=True)
    if source is None or (source.username, source.password) != SOURCE[1:]:
        raise AssertionError(f"{path.name}: source entry mismatch after reload")
    for title, expected in references(source.uuid.hex.upper()).items():
        entry = kp.find_entries(title=title, first=True)
        if entry is None or (entry.username, entry.password, entry.url) != expected:
            raise AssertionError(f"{path.name}: entry {title!r} mismatch after reload")
    print(f"{path.name}: {len(kp.entries)} entries, sha256={hashlib.sha256(path.read_bytes()).hexdigest()}")
    if keepassxc_cli:
        verify_keepassxc_lists_group(path, keepassxc_cli, PASSWORD, GROUP_NAME)


GENERATORS = [
    Generator(
        name="field-references",
        output_path=fixture_path("compatibility", "field-references.kdbx"),
        build=build,
        verify=verify,
    )
]
