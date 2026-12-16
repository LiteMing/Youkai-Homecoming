"""Map the pinned Forge Exposure release, including Mixin selectors, for local userdev.

This artifact uses SRG names directly in annotations, without a refmap. All
SRG identifiers in this release map unambiguously to official names. Keep
access transformers in SRG as in the ordinary ForgeGradle dependency cache.
"""
import hashlib
import os
from pathlib import Path
import re
import struct
import sys
import tempfile
import zipfile

SHA512 = ('1308f6b01cc763971c83f20420d30f94fe58d7a1c274618ab45a8a8a7657dab2'
          '4679800bf22acf49df96bd5dacee372e910e747d84fe1892b62703bb7a29676b')
SRG = re.compile(rb'[mf]_\d+_')
# JVM Spec 4.4. UTF-8 entries carry a length. Long/double take two slots.
SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4,
         12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def mappings(path):
    names = {}
    with path.open('rb') as source:
        for line in source:
            parts = line.split()
            if not parts or parts[0] not in (b'FD:', b'MD:'):
                continue
            key = parts[1].rsplit(b'/', 1)[-1]
            value = parts[2 if parts[0] == b'FD:' else 3].rsplit(b'/', 1)[-1]
            if names.setdefault(key, value) != value:
                names[key] = None
    return names


def map_class(data, names, used):
    def replace(match):
        key = match.group()
        if not names.get(key):
            raise ValueError(f'Missing or ambiguous official name for {key!r}')
        used.add(key)
        return names[key]

    count, = struct.unpack_from('>H', data, 8)
    result = bytearray(data[:10])
    offset = 10
    index = 1
    while index < count:
        tag = data[offset]
        offset += 1
        result.append(tag)
        if tag == 1:
            length, = struct.unpack_from('>H', data, offset)
            offset += 2
            # Work on ASCII identifiers in-place without decoding modified UTF-8.
            value = SRG.sub(replace, data[offset:offset + length])
            result.extend(struct.pack('>H', len(value)))
            result.extend(value)
        else:
            length = SIZES[tag]
            result.extend(data[offset:offset + length])
        offset += length
        index += 2 if tag in (5, 6) else 1
    result.extend(data[offset:])
    return result


def prepare(original, srg, output):
    if output.resolve() in (original.resolve(), srg.resolve()):
        raise ValueError('Provide a separate userdev output path')
    if hashlib.sha512(original.read_bytes()).hexdigest() != SHA512:
        raise ValueError('Expected unmodified exposure-forge-1.20.1-1.9.24.jar (Modrinth vPrmURi1)')
    names = mappings(srg)
    used, mixins = set(), set()
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        copy = Path(tmp) / 'userdev.jar'
        with zipfile.ZipFile(original) as source, zipfile.ZipFile(copy, 'w') as dest:
            for entry in source.infolist():
                data = source.read(entry)
                if entry.filename.endswith('.class'):
                    data = map_class(data, names, mixins if '/mixin/' in entry.filename else used)
                    if SRG.search(data):
                        raise ValueError(f'Unresolved SRG reference in {entry.filename}')
                dest.writestr(entry, data)
        if len(mixins) != 153 or len(used | mixins) != 1552:
            raise ValueError('Unexpected Exposure mapping coverage')
        os.replace(copy, output)
    print(f'Mapped {len(used | mixins)} unique SRG names, {len(mixins)} in Mixin classes')


if __name__ == '__main__':
    prepare(*(Path(arg) for arg in sys.argv[1:]))
