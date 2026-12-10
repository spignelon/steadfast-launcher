# Making a theme for Steadfast Launcher

Steadfast can import a theme from a `.zip` file (Settings > Appearance > **Import .zip**). A theme can restyle every screen: colours, corner shapes, panel and button frames, fonts, wallpaper, logo, clock, the mindful-pause screen, floating particles, icons and a few texts.

A theme is a folder with one file, `theme.json`, plus any pictures and fonts it refers to. Nothing runs: it is data only, so a theme cannot do anything except change how the app looks.

- [Quick start](#quick-start)
- [What goes in the zip](#what-goes-in-the-zip)
- [theme.json reference](#themejson-reference)
- [Colour roles: which colour paints what](#colour-roles-which-colour-paints-what)
- [Frames, 9-slice pictures and shapes](#frames-9-slice-pictures-and-shapes)
- [Pictures: sizes and tips](#pictures-sizes-and-tips)
- [Fonts](#fonts)
- [Limits and error messages](#limits-and-error-messages)
- [Testing and sharing](#testing-and-sharing)

## Quick start

An example theme lives in [`docs/theme-example/aurora`](theme-example/aurora). Zip it and import it:

```sh
cd docs/theme-example/aurora
zip -r ../aurora.zip .        # the files must sit at the top level of the zip
```

Copy `aurora.zip` to your phone, open **Settings > Appearance > Import .zip**, pick the file, and answer the prompt:

- **Yes, use everything**: the theme's wallpaper, font, clock, logo, effects and app-list style are all switched on.
- **Cancel, just the colours**: only the palette, shapes, frames and labels are applied. Nothing else about your setup changes.

Either way you can switch back later; Steadfast offers to bring back your previous look when you leave a theme.

To change a theme, edit the files, zip again and re-import. Importing a theme with the same `id` updates it in place.

## What goes in the zip

```
my-theme.zip
├── theme.json          required
├── art/
│   ├── wallpaper.jpg   home wallpaper
│   ├── pages.jpg       behind settings pages (optional)
│   ├── logo.png        transparent PNG
│   ├── pause.png       picture for the pause screen
│   └── dot.png         particle sprite
└── fonts/
    └── Title.ttf
```

- `theme.json` must be at the top of the zip. A single wrapping folder is also accepted (many zip tools add one).
- Names and folders are free. Every path in `theme.json` is relative to the zip's top and uses `/`.
- Allowed file types: `json`, `png`, `jpg`/`jpeg`, `webp`, `ttf`, `otf`, `txt`, `md`. Anything else makes the import fail.
- Only `theme.json` is required, and only `id` and `name` inside it. Every other key is optional and has a default. Unknown keys and values are ignored, so a theme written for a newer version still loads.
- `theme.json` may contain `//` and `/* */` comments and trailing commas.

## theme.json reference

Lengths are in dp unless said otherwise. A colour is `"#RRGGBB"` or `"#AARRGGBB"`, or a [role name](#colour-roles-which-colour-paints-what) such as `"accent"` where a key says so.

### Identity

| Key | Meaning |
| --- | --- |
| `format` | Always `1`. A theme with a higher number says "made for a newer version". |
| `id` | Required. Lower-case letters, digits and `-`, up to 40, starting with a letter or digit. Same id = same theme. |
| `name` | Required. Up to 40 characters, shown on the tile. |
| `author`, `version`, `description` | Shown on the theme's card. |

### `colors`

| Key | Default | Meaning |
| --- | --- | --- |
| `background` | `#000000` | Screen colour (and the top of the page gradient). |
| `backgroundEnd` | = background | Bottom of the gradient. |
| `surface` | worked out | Cards, sheets, fields. |
| `text` | `#F2F2F5` | Main text. |
| `textDim` | worked out | Secondary text. |
| `accent` | `#FFB454` | Highlights, switches, the active chip. |
| `onAccent` | worked out | Text on top of `accent`. |
| `secondary`, `tertiary` | accent | Second and third highlight (labels, glitch edges, ticks, glow). |
| `danger` | red | Delete and warning actions. |
| `dark` | `true` | Whether the palette is dark. Sets the status-bar icon colour and some tints. |

### `shape`

| Key | Values | Meaning |
| --- | --- | --- |
| `corners` | `round`, `cut`, `cut4`, `sharp` | Cards, sheets, fields. `cut` chamfers two opposite corners, `cut4` all four. |
| `radius` | number, default 1 | Scales the built-in corner size. |
| `buttons` | `pill`, `cut`, `square`, `round` | Buttons and chips. |
| `dots` | `circle`, `square`, `octagon` | Round icon buttons and swatches. |

### `panel` and `button`

Both use the same keys. `panel` frames cards, sheets and the search field; `button` frames pills, chips and icon buttons. See [Frames](#frames-9-slice-pictures-and-shapes).

| Key | Meaning |
| --- | --- |
| `style` | `none`, `line`, `double`, `ticks`, `glow`, `bevel`, `image` |
| `fill` | Replaces the surface colour. Alpha allowed, e.g. `#CC0B1014`. |
| `border` | Line colour. For `bevel` this is the light edge. |
| `borderWidth` | Line width. |
| `accent` | Second colour: the dark edge of a `bevel`, the corner tick of `ticks`. |
| `glow`, `glowRadius` | Glow colour and size for `glow`. |
| `tick` | Tick length for `ticks`. |
| `image`, `imageActive` | 9-slice pictures for `image` (normal and pressed/selected). |
| `slice` | `[left, top, right, bottom]` in picture pixels. Default `[8, 8, 8, 8]`. |
| `scale` | dp per picture pixel. |
| `pixelated` | Nearest-neighbour scaling (pixel art). |
| `textColor`, `textShadow` | Label colour and a drop shadow on `image` buttons. |
| `inset` | Extra padding inside an `image` frame so text clears the border. |

### `fonts`

`body` (all text when "Theme font" is on), `display` (titles, labels, buttons), `clock`. Each is a path to a `.ttf` or `.otf`.

### `type`

| Key | Meaning |
| --- | --- |
| `labelCaps`, `labelPrefix`, `labelSuffix`, `labelColor` | Section labels, e.g. prefix `"/// "` and suffix `"_"`. `labelColor` takes a role name. |
| `titleCaps`, `titleColor`, `titleWeight`, `titleSize` | Page titles. |
| `titleEffect` | `none`, `glitch`, `glow`, `shadow` |
| `titleRule` | The line under the title: `none`, `line`, `bar`, `notch`. |
| `letterSpacing` | Extra tracking for titles, in sp. |
| `buttonCaps`, `buttonSpacing`, `buttonWeight` | Button labels. |
| `cardTitleColor` | Colour of card titles (Tasks, Notes, Timer). |

### `background`

| Key | Meaning |
| --- | --- |
| `image` | Home wallpaper. Cropped to fill, centred on `focusX`/`focusY` (0 to 1). |
| `pagesImage` | Behind settings and other pages. Without it the home picture is reused, dimmed more. |
| `dim`, `pagesDim` | 0 to 1: how much black goes over each picture. |
| `blur`, `pagesBlur` | 0 to 1 blur for each. |
| `overlay` | `none`, `scanlines`, `grain`, `vignette`, `dots`, `grid`, with `overlayAlpha` and `overlayColor`. |
| `fadeBottom`, `fadeTop` | 0 to 1: fade the picture into the background colour at the bottom/top so the app list stays readable. |

The wallpaper, logo and particles only show when the user picked **Yes, use everything** (background set to "Theme").

### `logo`

| Key | Meaning |
| --- | --- |
| `image` | Transparent PNG. |
| `placement` | `top` (above the clock), `watermark` (faint, behind everything) or `none`. |
| `size` | Width in dp. |
| `opacity` | 0 to 1. |
| `align` | `start`, `center`, `end`. |
| `showInSettings`, `showOnPause` | Also show it at the top of Settings pages or on the pause screen. |
| `y` | For `watermark`: position as a fraction of the screen height. |

### `clock`

| Key | Meaning |
| --- | --- |
| `style` | `thin`, `bold`, `mono`, `analog`, `words`, `hud` (a label, big time, segment bar and date). |
| `color`, `dateColor`, `glowColor` | Colours or role names. |
| `glow` | Glow radius (0 = none). |
| `glitch` | A short glitch when the time changes. |
| `label` | Text above the time in the `hud` style. |
| `dateFormat` | [Java date pattern](https://developer.android.com/reference/java/text/SimpleDateFormat), e.g. `EEE dd MMM`. |
| `size` | Size in sp (0 = the style's default). |

### `effects.particles`

One sprite repeated and drifting over the home screen. Only while the home screen is visible and animations are on.

| Key | Meaning |
| --- | --- |
| `image` | Small PNG (64 px is plenty), drawn square, so keep the artwork centred in a square canvas. |
| `count` | Up to 40. |
| `speed` | 1 is normal. |
| `direction` | `down`, `up`, `drift`. |
| `minSize`, `maxSize` | In dp. |
| `spin` | Degrees per second (signed). |
| `opacity`, `sway` | 0 to 1, and side-to-side drift in dp. |

### `pause`

The mindful-pause screen. The theme can restyle it, but the rules do not change: the app opens only after the countdown, and **Not now** is always there.

| Key | Meaning |
| --- | --- |
| `image`, `imageSize` | Picture in the middle (transparent PNG) and its size. |
| `motion` | `none`, `rotate`, `pulse`, `breathe`. |
| `spinSeconds` | Seconds per turn for `rotate`. |
| `rings` | `circle`, `octagon`, `square`, `none`: the animated rings around the picture. |
| `ringColor` | Colour or role. |
| `background`, `backgroundDim` | Full-screen picture and how dark it is. |

### `icons`

Replace built-in icons with PNGs: `"icons": { "phone": "icons/phone.png" }`. By default the picture is painted in the text colour (so use a white-on-transparent picture); set `"iconTint": false` to draw the pictures as they are.

Names: `phone`, `camera`, `search`, `focus`, `plus`, `check`, `close`, `back`, `chevron`, `chevron-down`, `trash`, `edit`, `settings`, `info`, `eye`, `palette`, `home`, `lock`, `clock`, `pin`, `share`, `download`, `play`, `pause`, `reset`, `flag`, `skip`, `drag`, `contacts`, `message`, `calendar`.

### `home`

Applied with "use everything": `caps` (`normal`, `upper`, `lower`), `weight` (100 to 900), `sizeSp` (18 to 44), `align` (`start`, `center`, `end`).

### `texts`

Short replacements: `settingsLink` (the link under the app list), `searchHint`, and for the pause screen `pauseTag` (small line above the app name), `pauseTitle` (line under it), `breatheIn`, `breatheOut`, `stillWant`.

## Colour roles: which colour paints what

| Role | Where you will see it |
| --- | --- |
| `background` / `backgroundEnd` | Page background gradient when there is no picture. |
| `surface` | Card, sheet and field fill (unless `panel.fill` is set). |
| `text` | App names, clock, titles, body text. |
| `textDim` | Subtitles, hints, disabled text. |
| `accent` | Active chips, switches, links, the pause ring and button. |
| `onAccent` | Text and icons on `accent`. |
| `secondary` | Section labels, date, ticks, second glow. |
| `tertiary` | Third accent, glitch edge. |
| `danger` | Delete, remove and emergency actions. |

Wherever a key says "colour or role", `"accent"`, `"secondary"`, `"tertiary"`, `"text"`, `"textDim"`, `"background"`, `"surface"`, `"danger"` and `"onAccent"` work in place of hex.

## Frames, 9-slice pictures and shapes

`style` decides how a panel or button is drawn on top of the shape from `shape`:

- `none`: just the fill.
- `line`: a `border` outline.
- `double`: two outlines, a thin one inside a thicker one.
- `ticks`: an outline with short accent ticks at the corners.
- `glow`: an outline plus a soft glow in `glow` (or `border`).
- `bevel`: a raised or sunken edge, light on the top and left (`border`), dark on the bottom and right (`accent`).
- `image`: a 9-slice picture.

**9-slice** stretches one small picture to any size without distorting its edges. `slice: [l, t, r, b]` says how many pixels from each side are the fixed border; the middle stretches. Draw the picture at its natural size (a 16 x 16 PNG for a pixel-art button) and use `scale` to enlarge it: `scale: 3` draws each picture pixel as 3 dp. Turn on `pixelated` for crisp pixels. Give a button `imageActive` for the pressed or selected look, `textColor` for its label, and `inset` if text touches the border.

## Pictures: sizes and tips

| Picture | Suggested | Notes |
| --- | --- | --- |
| Wallpaper | 1080 x 2400 JPG, under about 1.5 MB | Keep the busy part away from the clock and the app list (use `focusX`/`focusY`, `dim` and `fadeBottom`). |
| Pages picture | 1080 x 2400 JPG | Dark and calm; text sits on it. Or leave it out. |
| Logo | PNG with transparency, under 1000 px wide | Light colours work best on dark themes. |
| Pause picture | PNG with transparency, about 600 px | Rotates, pulses or breathes. |
| Particle | 64 x 64 PNG | Centred in the square. |
| 9-slice | 8 to 32 px PNG | Use `pixelated` for pixel art. |

Pictures are decoded at screen size, so a big image costs time to load rather than memory. Keep a theme under 80 MB in all (and each file under 25 MB); a few MB is normal. Users can swap the wallpaper, pages picture, logo or pause picture of an installed theme from its card in Appearance without editing the zip.

## Fonts

Use `.ttf` or `.otf` files. Variable fonts work, but only their default weight is used. Fonts must allow embedding in an app: the Open Font Licence on [Google Fonts](https://fonts.google.com) is the easy choice. Check that the font has the characters your theme uses (digits for the clock, and `/ [ ] _` for labels). A font that Android cannot read makes the import fail with a message naming it.

## Limits and error messages

| Limit | Value |
| --- | --- |
| Files in the zip | 400 |
| Size in all / per file | 80 MB / 25 MB |
| `theme.json` | 256 KB |
| Particles | up to 40 |

| Message | What to do |
| --- | --- |
| That file isn't a readable .zip. / That zip is empty or isn't a .zip file. | Re-create the zip. |
| That zip has no theme.json at its top level. | Put `theme.json` at the root (or inside a single wrapping folder). |
| theme.json couldn't be read: ... | The JSON has a mistake; the message says roughly where. |
| theme.json needs an "id" ... / a "name" ... | Add them. |
| theme.json mentions "x" but it isn't in the zip. | A path is misspelled or the file is missing. Paths are case-sensitive. |
| "x" isn't a picture Android can read. / isn't a font Android can read. | Re-export the file. |
| "x" isn't allowed in a theme. | Remove files that are not pictures, fonts, text or json. |
| That zip has an unsafe path ... | A file name contains `..`. Re-zip from inside the folder. |
| This theme was made for a newer version of Steadfast. | Update the app. |

## Testing and sharing

- Import on a phone or emulator, then open home, search, a long-press menu, the mindful pause (set a pause on an app first), Settings and Appearance. Check long app names and a big system font size.
- The clock sits over the wallpaper, so check the time is readable in every style the user might pick.
- Backups store only which theme is selected, not the theme files. After restoring on a new phone, import the zip again.
- Only put pictures and fonts in a theme that you made or have the right to share. Official logos and artwork belong to their owners: keep themes built from them for your own phone and do not share or publish them.
