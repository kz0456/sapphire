# Translations

Translations are in `client/shared/sui/resources/assets/sapphire/words`, one text per line:

    English | es | fr | pl | ja | ko | zh

- `~` is a non-breaking space and `\n` is a new line.
- Leave a column empty to show the English text.
- `Default{profile}` is a translation for one place only, used with `T.in("profile", "Default")`.
- Plurals list every form: `%d clip / %d clips`.
- Keep every `%s`. Use `%2$s ... %1$s` if the order changes.

After a change, run:

```
python client/shared/text/check.py
python client/shared/text/fonts.py <fonts>
```

## Style

- Keep texts short enough to fit. Don't cut them off with "...".
- Use Minecraft's own names for items, effects and game terms.
- Spanish: neutral, with "tú".
- French: infinitives on buttons, "vous" in sentences.
- Polish: informal and gender neutral.
- Japanese: nouns on labels, です／ます in sentences.
- Korean: nouns on labels, 합니다 in sentences.
- Chinese: Simplified, with 你.
