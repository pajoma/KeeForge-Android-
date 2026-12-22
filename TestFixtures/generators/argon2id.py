"""`compatibility/argon2id.kdbx` -- a KDBX4 fixture that derives its key with
Argon2id. pykeepass's template and every other fixture use Argon2d or AES-KDF.

The KDF is changed in the low-level Construct header, as in
`argon2_high_iterations`; pykeepass picks the Argon2 variant from the same UUID
when it derives the key on `save()`.
"""

import hashlib
from pathlib import Path

from ._common import (
    ARGON2ID_UUID,
    Generator,
    drop_rawcopy_cache,
    fixture_path,
    kdf_parameters,
    new_database,
    parse_outer_header,
    pykeepass,
    verify_keepassxc_lists_group,
)

PASSWORD = "argon2id"
GROUP_NAME = "Argon2id"
ENTRY = ("Argon2id Entry", "argon2id-user", "Argon2idSecret1")
KDF_ITERATIONS = 2
KDF_MEMORY_BYTES = 8 * 1024 * 1024
KDF_PARALLELISM = 2


def build(path: Path) -> None:
    kp = new_database(path, PASSWORD)
    kdf = kp.kdbx.header.value.dynamic_header.kdf_parameters.data.dict
    kdf["$UUID"].value = ARGON2ID_UUID
    kdf["I"].value = KDF_ITERATIONS
    kdf["M"].value = KDF_MEMORY_BYTES
    kdf["P"].value = KDF_PARALLELISM
    drop_rawcopy_cache(kp)
    group = kp.add_group(kp.root_group, GROUP_NAME)
    kp.add_entry(group, *ENTRY, url="https://argon2id.example.com")
    kp.save()


def verify(path: Path, keepassxc_cli: str | None) -> None:
    raw = path.read_bytes()
    kdf = kdf_parameters(parse_outer_header(raw))
    expected = {"$UUID": ARGON2ID_UUID, "I": KDF_ITERATIONS, "M": KDF_MEMORY_BYTES, "P": KDF_PARALLELISM}
    if {key: kdf.get(key) for key in expected} != expected:
        raise AssertionError(f"{path.name}: KDF parameters mismatch")
    kp = pykeepass.PyKeePass(str(path), password=PASSWORD)
    entry = kp.find_entries(title=ENTRY[0], first=True)
    if entry is None or (entry.username, entry.password) != ENTRY[1:]:
        raise AssertionError(f"{path.name}: entry mismatch after reload")
    print(f"{path.name}: kdf=argon2id, sha256={hashlib.sha256(raw).hexdigest()}")
    if keepassxc_cli:
        verify_keepassxc_lists_group(path, keepassxc_cli, PASSWORD, GROUP_NAME)


GENERATORS = [
    Generator(
        name="argon2id",
        output_path=fixture_path("compatibility", "argon2id.kdbx"),
        build=build,
        verify=verify,
    )
]
