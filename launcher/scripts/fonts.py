"""Cuts the launcher's Japanese, Korean and Chinese fonts down to the letters in words.txt.

    python launcher/scripts/fonts.py FONTS

FONTS holds NotoSansJP.ttf and NotoSansSC.ttf (variable, github.com/google/fonts) and PretendardVariable.ttf
(github.com/orioncactus/pretendard). Needs fonttools and brotli. Run it after adding words; a letter that is not in
them comes from Windows.
"""
import os, sys

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = ROOT + "/renderer/public/assets/fonts/"
FACES = {"ja": (4, "NotoSansJP.ttf"), "ko": (5, "PretendardVariable.ttf"), "zh": (6, "NotoSansSC.ttf")}
# The names in the language list, and what a player's own file and account names may bring along.
ALWAYS = "日本語한국어简体中文、。「」（）：；？！／～…·“”"


def main(fonts):
    rows = [line.split("|") for line in open(ROOT + "/src/main/words.txt", encoding="utf-8")
            if line.strip() and not line.startswith("#")]
    for language, (column, file) in FACES.items():
        # Each font also draws the other languages' names, so the list never mixes two fonts in a word.
        letters = set(ALWAYS + "年月日년월일" + "".join(cells[column] for cells in rows))
        font = TTFont(os.path.join(fonts, file))
        options = subset.Options(hinting=False, layout_features=[], name_IDs=[0, 13, 14], notdef_outline=True)
        options.drop_tables += ["GSUB", "GPOS", "GDEF", "BASE", "vhea", "vmtx", "VORG", "DSIG"]
        cut = subset.Subsetter(options)
        cut.populate(unicodes=[ord(letter) for letter in letters if ord(letter) > 0xFF])
        cut.subset(font)
        font = instantiateVariableFont(font, {"wght": (400, 800)})
        # Pretendard's name is reserved for the whole font.
        for which, text in ((1, f"Sapphire {language}"), (2, "Regular"), (4, f"Sapphire {language}"), (6, f"Sapphire-{language}")):
            font["name"].setName(text, which, 3, 1, 0x409)
        font.flavor = "woff2"
        path = OUT + f"sapphire-{language}.woff2"
        font.save(path)
        print(f"{language}: {len(font.getBestCmap())} letters, {os.path.getsize(path) // 1024} KB")


main(sys.argv[1])
