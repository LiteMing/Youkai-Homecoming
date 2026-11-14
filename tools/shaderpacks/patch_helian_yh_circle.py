"""Patch the installed Helian 0.6.10 shader into a separate, reproducible candidate ZIP.

Usage: python tools/shaderpacks/patch_helian_yh_circle.py INPUT.zip OUTPUT.zip
The source ZIP is never edited; all unrelated entries and license headers are preserved.
"""
from copy import copy
from pathlib import Path
import hashlib
import json
import re
import sys
from zipfile import ZipFile, ZIP_DEFLATED

PROGRAM = "shaders/programs/composite/Composite9.frag"
PROPERTIES = "shaders/shaders.properties"
INCLUDE = "shaders/libs/YhSpellCircle.glsl"
DIRECTIVE = "customTexture.yhSpellCircle = youkaishomecoming:textures/effect/spell_circle_overlay"
IMPORT = '#include "/libs/YhSpellCircle.glsl"'
CALL = "    texBuffer3.rgb = yhCompositeSpellCircle(texBuffer3.rgb, texcoord);"
BLOOM = "shaders/programs/composite/Composite10.frag"
EMISSION = "shaders/libs/YhProjectileEmission.glsl"
EMISSION_DIRECTIVE = "customTexture.yhProjectileEmission = youkaishomecoming:textures/effect/projectile_emission"
EMISSION_IMPORT = '#include "/libs/YhProjectileEmission.glsl"'


def patch(source, destination):
    source, destination = Path(source).resolve(), Path(destination).resolve()
    if source == destination:
        raise ValueError("Source and candidate must differ")
    include = Path(__file__).with_name("helian_yh_circle.glsl").read_bytes()
    with ZipFile(source) as original:
        assert original.testzip() is None
        assert len(original.namelist()) == len(set(original.namelist()))
        program = original.read(PROGRAM).decode("utf-8")
        properties = original.read(PROPERTIES).decode("utf-8")
        anchor = '#include "/libs/GbufferData.glsl"'
        final = "    texBuffer3 = vec4(pow(clamp(solidColor * 0.1, 0.0, 1.0), vec3(2.2)) * 100.0, 1.0);"
        assert program.count(anchor) == program.count(final) == 1, "Unsupported Helian composite layout"
        assert "colortex3MipmapEnabled = true" in original.read(
            "shaders/programs/composite/Composite10.frag").decode("utf-8")
        newline = "\r\n" if "\r\n" in program else "\n"
        if IMPORT not in program:
            program = program.replace(anchor, anchor + newline + IMPORT).replace(final, final + newline + CALL)
        assert program.count(IMPORT) == program.count(CALL) == 1
        for directive in [DIRECTIVE, EMISSION_DIRECTIVE]:
            key = directive.split(" = ")[0]
            matches = [line.strip() for line in properties.splitlines() if line.strip().startswith(key + " ")]
            if matches:
                assert matches == [directive], "Conflicting dynamic texture directive"
            else:
                properties += "\n" + directive + "\n"
        bloom = original.read(BLOOM).decode("utf-8")
        if EMISSION_IMPORT not in bloom:
            bloom = bloom.replace(anchor, anchor + newline + EMISSION_IMPORT)
            start, end = bloom.index("vec3 calculateBloomBase("), bloom.index("float getAvgBrightness(")
            section, count = re.subn(r"textureLod\(colortex3,\s*(.+?),\s*lod\)\.rgb",
                                    r"yhBloomRadiance(\1, lod)", bloom[start:end])
            assert count == 5, "Unsupported Helian bloom sampling layout"
            bloom = bloom[:start] + section + bloom[end:]
        assert bloom.count("yhBloomRadiance(") == 5 and bloom.count(EMISSION_IMPORT) == 1
        emission = Path(__file__).with_name("helian_yh_projectile.glsl").read_bytes()
        replacements = {PROGRAM: program.encode("utf-8"), PROPERTIES: properties.encode("utf-8"),
                        INCLUDE: include, BLOOM: bloom.encode("utf-8"), EMISSION: emission}
        destination.parent.mkdir(parents=True, exist_ok=True)
        with ZipFile(destination, "w", compression=ZIP_DEFLATED) as output:
            output.comment = original.comment
            for info in original.infolist():
                output.writestr(copy(info), replacements.get(info.filename, original.read(info.filename)))
            for name, data in replacements.items():
                if name not in original.namelist():
                    output.writestr(name, data)
        with ZipFile(destination) as output:
            assert output.testzip() is None
            changed = [n for n in original.namelist() if output.read(n) != original.read(n)]
            assert set(changed) <= set(replacements)
            added = sorted(set(output.namelist()) - set(original.namelist()))
            assert set(added) <= {INCLUDE, EMISSION}
            for name, value in replacements.items():
                assert output.read(name) == value
    return {"source": str(source), "source_sha256": hashlib.sha256(source.read_bytes()).hexdigest(),
            "candidate": str(destination), "candidate_sha256": hashlib.sha256(destination.read_bytes()).hexdigest(),
            "changed_entries": changed, "added_entries": added}


if __name__ == "__main__":
    print(json.dumps(patch(*sys.argv[1:]), ensure_ascii=False, indent=2))
