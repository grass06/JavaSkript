# The docs

This is what's at https://grass06.github.io/script.java/. It's made with React, and what moves on it comes from
[coss ui](https://coss.com/ui).

## Change them

You need [Node.js](https://nodejs.org) 24 or newer.

```
npm install
npm run dev
```

Then open the address it gives you. The page changes while you write.

```
npm run deploy
```

This tests, builds and publishes it. Commit your changes too, because only the finished page goes online with this.

## Texts and examples

They're in `content`. A file is a group in the list on the left, and every `##` in it is a page.

| In the file | On the page |
|---|---|
| ` ```java ` | An example. When it isn't a whole script, it's one that goes in `load()`. |
| ` ```java wrong ` and then ` ```text ` | A mistake, and what the console says about it |
| ` ```skript ` and then ` ```java ` | The same in both, next to each other |
| ` ```chat ` | What players see, with colors, hints and clicks |
| ` ```java shared/Coins.java ` | Code that scripts share, for the examples below it |
| ` ```gradle build.gradle ` | Another file, with its name |
| `<!-- search: craft recipe -->` | More words that find this page, with the most important ones first |

`./gradlew test` in the folder above compiles every example, and `./gradlew e2eTest` runs them on a real server. It also
checks that the console really says what's in the docs.

## The rest

- `src/components` is what's on the page, and `src/ui` are the parts from coss ui.
- `src/style.css` has the colors and the font. The letters are only sharp at 18, 36 and 54 px.
- `scripts/build.ts` writes every page as its own file, so it's there right away and search engines can read it.
