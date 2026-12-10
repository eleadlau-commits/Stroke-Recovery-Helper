# Patient-side design system ("quiet paper")

Code: `android/.../Design.kt` (palette `Pal`, fonts, line-icon set `LineIcon`) and `Ui.kt` (theme, `BigButton`, `Pic`, `CalmCheck`, `Dots`, `TopBar`).

- **Type**: Atkinson Hyperlegible Next (res/font, SIL OFL, licence in docs/) for Latin; Cantonese falls back to the phone's Noto Sans CJK. One big word 50-54 sp, controls 26 sp semibold.
- **Colour**: warm paper background, ink 13:1, deep teal accent, clay / sage / plum quiet tile tints. No red or green for right and wrong.
- **Icons**: one line-icon style drawn from path data. The activity registry still holds emoji; `BigButton` and the home tiles map each known emoji to a line icon (`hasLineIcon`), so adding an icon means one line in `iconPaths`.
- **Pictures**: every picture goes through `Pic`: same white tile, hairline border, same radius, for photos, pack illustrations and the emoji fallback. Remaining mismatch: items with no pack picture still show an emoji; fix by filling them in the content pack (not by styling).
- **Feedback**: press scale 0.97 plus a light haptic tick; the praise/finish mark is `CalmCheck` (sage ring, check eases in). No stars, no flashing, no timers.
- **Known gaps**: Games.kt game tiles still show `game.emoji`; carer theme unchanged; Cantonese-specific type tuning (line height) untested on device.
