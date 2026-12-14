---
name: "QuadCall — Futuristic Glassmorphism Design System"
description: "A dark-mode 3D glassmorphism design system for QuadCall, pairing deep navy and purple atmospheric gradients with translucent frosted glass cards and cyan glowing borders."
---

## Overview

QuadCall is a next-generation voice and video communications app built around speed, clarity, and futuristic precision. The visual language pairs a deep navy-to-purple atmospheric backdrop with suspended 3D glassmorphic cards, crisp cyan rim-lighting, and luminous electric-blue primary actions. Inspired by modern spatial UI and high-contrast dark interfaces, the system balances dramatic depth with effortless readability for mobile-first communication flows.

## Colors

The palette anchors on deep midnight navy surfaces (`#0D1228`) layered with translucent frosted glass containers, illuminated by electric blue primary actions (`#2563EB`), vibrant cyan highlights (`#4CD7F6`), and rich violet atmospheric accents (`#8343F4`).

- **Primary & Primary Container:** Electric blue (`#2563EB`) drives high-priority actions like the glowing LOGIN button, paired with `#EEEFFF` text for crisp legibility.
- **Secondary (Cyan Glow):** Luminous cyan (`#4CD7F6`) defines interactive focus rings, glowing glass card borders, and text links.
- **Tertiary (Violet Depth):** Deep purple (`#8343F4`) and soft lavender (`#D2BBFF`) power ambient 3D spheres and background gradients.
- **Surfaces & Neutrals:** Deep navy tones (`#080D22` to `#2F334B`) provide high-contrast backing for frosted glass layers (`bg-surface-container/60` with `backdrop-blur-xl`).

```yaml
colors:
  primary: "#B4C5FF"
  on-primary: "#002A78"
  primary-container: "#2563EB"
  on-primary-container: "#FFFFFF"
  primary-50: "#346EF6"
  secondary: "#4CD7F6"
  on-secondary: "#003640"
  secondary-container: "#03B5D3"
  on-secondary-container: "#00424E"
  secondary-70: "#1ABBD9"
  tertiary: "#D2BBFF"
  on-tertiary: "#3F008E"
  tertiary-container: "#8343F4"
  on-tertiary-container: "#F7EDFF"
  tertiary-50: "#8D4FFF"
  error: "#FFB4AB"
  on-error: "#690005"
  error-container: "#93000A"
  on-error-container: "#FFDAD6"
  background: "#0D1228"
  on-background: "#DDE1FF"
  surface: "#0D1228"
  surface-dim: "#0D1228"
  surface-bright: "#333850"
  surface-container-lowest: "#080D22"
  surface-container-low: "#151A31"
  surface-container: "#191E35"
  surface-container-high: "#242940"
  surface-container-highest: "#2F334B"
  on-surface: "#DDE1FF"
  surface-variant: "#434655"
  on-surface-variant: "#C3C6D7"
  outline: "#8D90A0"
  outline-variant: "#434655"
  inverse-surface: "#DDE1FF"
  inverse-on-surface: "#2A2F47"
  inverse-primary: "#0053DB"
  shadow: "#000000"
  scrim: "#000000"
```

## Typography

Typography pairs **Wix Madefor Display** for geometric, futuristic headings with **Ubuntu** for clean, high-legibility form inputs, labels, and body copy, and **Fira Code** for technical identifiers or numeric readouts. Every display and headline level above `32px` includes a `-mobile` counterpart.

```yaml
typography:
  display-lg:
    fontFamily: "Wix Madefor Display"
    fontSize: 40px
    fontWeight: 700
    lineHeight: 46px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Wix Madefor Display"
    fontSize: 30px
    fontWeight: 700
    lineHeight: 36px
    letterSpacing: -0.4px
  headline-lg:
    fontFamily: "Wix Madefor Display"
    fontSize: 34px
    fontWeight: 700
    lineHeight: 40px
    letterSpacing: -0.3px
  headline-lg-mobile:
    fontFamily: "Wix Madefor Display"
    fontSize: 26px
    fontWeight: 700
    lineHeight: 32px
    letterSpacing: -0.25px
  headline-md:
    fontFamily: "Wix Madefor Display"
    fontSize: 22px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.15px
  title-lg:
    fontFamily: "Wix Madefor Display"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Ubuntu"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Ubuntu"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0.1px
  label-lg:
    fontFamily: "Ubuntu"
    fontSize: 15px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0.3px
  label-md:
    fontFamily: "Ubuntu"
    fontSize: 13px
    fontWeight: 500
    lineHeight: 18px
    letterSpacing: 0.2px
  label-sm:
    fontFamily: "Ubuntu"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.3px
  mono-md:
    fontFamily: "Fira Code"
    fontSize: 13px
    fontWeight: 500
    lineHeight: 18px
    letterSpacing: 0px
```

## Layout & Spacing

Mobile-first centered single-column layout designed for portrait Android viewports (`1080 × 2400 px` logical `390 × 867` / `390 × 884` frame) with generous outer breathing room so the floating 3D spheres and gradient backdrop frame the central glass card. Built on a strict `8px` spacing grid with a `4px` half-step.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 16px
  gutter-lg: 24px
  gutter-xl: 32px
  section: 48px
  page-margin: 24px
```

## Elevation & Depth

Depth is achieved through **3D Glassmorphism**:
- **Atmospheric Backdrop:** A deep navy-to-purple radial and linear gradient canvas (`surface-container-lowest` to `surface` with `tertiary-container` and `secondary` ambient glows) hosting soft 3D spherical orbs that sit behind the glass plane.
- **Frosted Glass Card:** Translucent dark glass (`bg-surface-container/60` with `backdrop-blur-2xl`), a crisp `1px` cyan-tinted luminous border (`border-secondary/40`), and an outer cyan/blue ambient shadow (`shadow-[0_0_40px_rgba(76,215,246,0.16)]`) plus a subtle top inner specular highlight.
- **Luminous Actions:** Primary CTA buttons emit a soft electric-blue glow (`shadow-[0_8px_28px_rgba(37,99,235,0.55)]`) to lift them above the frosted surface.

## Shapes

Generous, modern rounded geometry unifies the 3D glass aesthetic:
- **Glass Cards:** `24px` (`rounded-xl`) or `28px` (`rounded-2xl`) corners for the main floating login card.
- **Inputs & Buttons:** Pill-shaped (`9999px`, `rounded-full`) or soft-rounded (`16px`, `rounded-lg`) controls with consistent internal padding.

```yaml
rounded:
  sm: 6px
  DEFAULT: 12px
  md: 16px
  lg: 20px
  xl: 24px
  2xl: 28px
  full: 9999px
```

## Motion & Micro-interaction

Interactions feel responsive and fluid. Button hover/active states and input focus cyan-glow transitions complete within `150ms`, while glass card entrance and modal transitions decelerate smoothly over `300ms`. All animations honor `prefers-reduced-motion` and animate only `transform`, `opacity`, and `color`/`box-shadow`.

```yaml
motion:
  state-change:
    duration: 150ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 300ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 180ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

- **Tone of Voice:** Confident, concise, and modern—never verbose or cliché.
- **Capitalisation:** Title Case for primary brand/welcome headings and primary CTA (`Welcome Back`, `LOGIN`), Sentence case for helper copy and links (`Forgot Password?`, `Sign in with Google`).
- **Labels & Actions:** Clear, direct action labels (`LOGIN`, `Continue with Google`, `Sign Up`) without filler.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Input Field** → `@components/input-field.html` — `input-field-text`, `input-field-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
