"""Checks the word lists: python client/shared/text/check.py [--all]

Every row has its six languages, the same %s and \\n as the English, enough plural forms, and every text the code
passes to T is there. --all also lists the rows that are the same as the English on purpose.
"""
import collections, glob, os, re, sys

sys.stdout.reconfigure(encoding="utf-8")
CLIENT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../..")).replace("\\", "/") + "/"
WORDS = CLIENT + "shared/sui/resources/assets/sapphire/words/"
LANGUAGES = ["es", "fr", "pl", "ja", "ko", "zh"]
LITERAL = r'"((?:[^"\\]|\\.)*)"'


def rows():
    for path in sorted(glob.glob(WORDS + "*.txt")):
        for number, line in enumerate(open(path, encoding="utf-8").read().split("\n"), 1):
            if line and not line.startswith("#"):
                yield os.path.basename(path), number, [cell.strip() for cell in line.split("|")]


def plain(java):
    java = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), java)
    return java.replace('\\"', '"').replace("\\'", "'").replace("\\n", "\n").replace("\\\\", "\\")


def argument(source, at):
    """The text from `at` to the next comma or bracket of the same call."""
    depth, i, quoted = 0, at, False
    while i < len(source):
        c = source[i]
        if quoted:
            if c == "\\": i += 1
            elif c == '"': quoted = False
        elif c == '"': quoted = True
        elif c == "(": depth += 1
        elif c == ")":
            if depth == 0: return source[at:i], i
            depth -= 1
        elif c == "," and depth == 0: return source[at:i], i
        i += 1
    return "", i


def used():
    """Every text the code passes to T, with the kind of call and the file."""
    for tree in ("shared", "1.7.10/mods", "1.8.9/mods"):
        for path in glob.glob(CLIENT + tree + "/**/*.java", recursive=True):
            path = path.replace("\\", "/")
            if "/build/" in path or "/renderer/" in path: continue
            source = open(path, encoding="utf-8").read().replace("\r", "")
            for call in re.finditer(r"\bT\.(t|f|in|n)\(", source):
                kind, place = call.group(1), ""
                text, end = argument(source, call.end())
                if kind in ("in", "n"):
                    if kind == "in":
                        name = re.fullmatch(LITERAL, text.strip())
                        if not name: continue
                        place = "{" + plain(name.group(1)) + "}"
                    text, end = argument(source, end + 1)
                text = re.sub(r'(equals|startsWith|endsWith)\("(?:[^"\\]|\\.)*"\)|== *"(?:[^"\\]|\\.)*"', "", text)
                for literal in re.findall(LITERAL, text):
                    word = re.sub("^(§.)+", "", plain(literal))
                    if re.search("[A-Za-z]", word): yield word, place, kind, os.path.basename(path)


def main():
    faults, known, same = [], {}, []
    for file, number, cells in rows():
        where = f"{file}:{number}"
        key = cells[0].replace("\\n", "\n")
        if len(cells) != 7:
            faults.append(f"{where} has {len(cells)} columns: {cells[0]}")
            continue
        if key in known: faults.append(f"{where} is also in {known[key][0]}: {key}")
        known[key] = where, cells[1:]
        english = re.sub(r"\{[^{}]*\}$", "", cells[0])
        forms = english.split(" / ")
        counted = len(forms) == 2 and "%d" in forms[1]
        for language, word in zip(LANGUAGES, cells[1:]):
            if not word:
                same.append(f"{where} {language}: {english}")
                continue
            parts = word.split(" / ") if counted else [word]
            want = {"es": 2, "fr": 2, "pl": 3}.get(language, 1)
            if counted and len(parts) not in (want, 1): faults.append(f"{where} {language} has {len(parts)} forms: {word}")
            asked = sorted(re.findall(r"%\d*\$?\.?\d*[a-z]", forms[-1]))
            for part in parts:
                given = sorted(re.sub(r"\d\$", "", hole) for hole in re.findall(r"%\d*\$?\.?\d*[a-z]", part))
                if given != asked: faults.append(f"{where} {language} has other places: {word}")
            if "~" in word and language in ("ja", "ko", "zh"): faults.append(f"{where} {language} has a ~, which is drawn as a space: {word}")
            if word.count("\\n") != cells[0].count("\\n") and "\\n" in cells[0] + word: faults.append(f"{where} {language} breaks lines elsewhere: {word}")
            if re.search(r"  |~~| ~|~ ", word): faults.append(f"{where} {language} has a double space: {word}")
            if language == "fr" and re.search(r"[^~\s\d:]([:;!?»])(?=~|\s|$)|«[^~]", word): faults.append(f"{where} fr needs ~ at its punctuation: {word}")
            if language in ("ja", "zh") and re.search(r"[\u3040-\u9fff][,!?;](?!\d)", word): faults.append(f"{where} {language} has a narrow sign: {word}")
    missing = collections.OrderedDict()
    for word, place, kind, file in used():
        if word + place not in known and word not in known: missing.setdefault(word, file)
    faults += [f"{file} uses a text that is in no list: {word!r}" for word, file in missing.items()]
    print("\n".join(faults))
    if "--all" in sys.argv: print("\n".join(same))
    print(f"{len(known)} texts, {len(faults)} faults, {len(same)} left as the English")
    sys.exit(bool(faults))


if __name__ == "__main__":
    main()
