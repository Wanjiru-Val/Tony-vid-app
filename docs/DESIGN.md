# Design

The app follows a "designed, not generated" playbook: quiet chrome, richness only in real content, every value a decision.

## Direction

- **Product:** a personal video editor for cutting phone footage into finished videos.
- **Character:** precise, quiet, hands-on.
- **World:** a cutting room at night. Warm, tungsten-tinted dark greys; the footage is the brightest thing on screen.
- **Moment:** the footage (preview and filmstrip). Everything else stays near-neutral so colour can be judged honestly.
- **Signature:** the playhead, an amber line with its timecode in monospace riding on top. The same amber marks the selected clip and the Export button, and nothing else.

## Tokens (see `ui/theme/Theme.kt`)

- Neutrals: OKLCH hue 70; background L 15, surfaces L 19 / 23 / 28 / 34, preview L 10.
- Text: L 93, 72, 61 (all at least 4.5:1 on their surfaces).
- Accent: amber `oklch(78% 0.14 70)`, under 5% of any screen.
- Type: Schibsted Grotesk (titles, 500), Inter (interface, 400/500), JetBrains Mono (timecodes only, tabular figures). Scale 1.25 from 16.
- Spacing: 2, 4, 8, 12, 16, 24, 40. Radii: controls 10, cards 16, panels 20.
- Motion: tools press to 0.96 in 120 ms; panels use the system slide. Haptic ticks on snap and split.

## Rules

- No gradients between hues, glows, glass, tracked capitals or dotted meta strings.
- One filled accent action per screen. Panels stop at about 55% of the screen height so the video stays visible.
- Tools are grouped into tabs so none hide off-screen.
