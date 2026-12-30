"""Cuts the Japanese, Korean and Chinese menu fonts down to the letters in use.

    python client/shared/text/fonts.py FONTS GAME...

FONTS holds NotoSansJP.ttf and NotoSansSC.ttf (variable, github.com/google/fonts, ofl/notosansjp and ofl/notosanssc) and
Pretendard-Regular.ttf and Pretendard-Bold.ttf (github.com/orioncactus/pretendard). GAME is an assets folder of the
game, for the letters of item and key names. Needs fonttools. A letter that is not in them comes from the computer.
"""
import glob, io, json, os, sys

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

import check

OUT = check.CLIENT + "shared/sui/resources/assets/sapphire/ui/font/"
FACES = {
    "ja": ("ja_JP", ("NotoSansJP.ttf", 400), ("NotoSansJP.ttf", 700)),
    "ko": ("ko_KR", ("Pretendard-Regular.ttf", None), ("Pretendard-Bold.ttf", None)),
    "zh": ("zh_CN", ("NotoSansSC.ttf", 400), ("NotoSansSC.ttf", 600)),
}
# punctuation and full-width forms a player types
SIGNS = "".join(map(chr, range(0x3000, 0x3016))) + "‘’“”…～！？：；，．（）［］／％＋－＝＆＠＃＊・ー"
KANA = "".join(map(chr, range(0x3041, 0x3097))) + "".join(map(chr, range(0x30A1, 0x30FD)))


def game_words(assets, name):
    index = json.load(open(glob.glob(assets + "/indexes/*.json")[0]))["objects"]
    at = index.get(f"minecraft/lang/{name}.lang") or index.get(f"minecraft/lang/{name.lower()}.lang")
    return open(f"{assets}/objects/{at['hash'][:2]}/{at['hash']}", encoding="utf-8").read()


def main(fonts, games):
    for number, (language, (name, regular, bold)) in enumerate(FACES.items()):
        column = 1 + check.LANGUAGES.index(language)
        ours = set("".join(cells[column] for _, _, cells in check.rows())) | set(SIGNS)
        if language == "ja": ours |= set(KANA)
        game = set("".join(game_words(path, name) for path in games))
        for weight, (file, value), letters in (("r", regular, ours | game), ("b", bold, ours)):
            font = TTFont(os.path.join(fonts, file))
            if value: font = instantiateVariableFont(font, {"wght": value})
            options = subset.Options(hinting=False, layout_features=[], name_IDs=[0, 13, 14], notdef_outline=True)
            options.drop_tables += ["GSUB", "GPOS", "GDEF", "BASE", "vhea", "vmtx", "VORG", "STAT", "DSIG"]
            cut = subset.Subsetter(options)
            cut.populate(unicodes=[ord(c) for c in letters if ord(c) > 0xFF])
            cut.subset(font)
            # Pretendard's name is reserved for the whole font
            for which, text in ((1, f"Sapphire {language}"), (2, "Bold" if weight == "b" else "Regular"),
                                (4, f"Sapphire {language} {weight}"), (6, f"Sapphire-{language}-{weight}")):
                font["name"].setName(text, which, 3, 1, 0x409)
            path = OUT + f"{language}-{weight}.ttf"
            font.save(path)
            print(f"{language}-{weight}: {len(font.getBestCmap())} letters, {os.path.getsize(path) // 1024} KB")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2:])
