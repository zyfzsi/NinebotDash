// Copyright (c) 2026 shaun071212-cell <https://github.com/shaun071212-cell>
// SPDX-License-Identifier: GPL-3.0-only
// Licensed under the GNU General Public License v3.0 with additional terms under Section 7 (see NOTICE).

import Foundation

// @ninebot-theme
// id: claudechan
// swiftCase: claudeChan
// kotlinCase: CLAUDE_CHAN
// tier: community
// order: 1071
// name: Claude 大小姐
// shortTag: 二次元陪骑
// subtitle: 矢量 Q 版大小姐 · 随车速飘发 · 心情气泡
// description: 暖色夜幕下，一位原创矢量 Q 版大小姐坐镇左侧陪你骑行：会眨眼、会呼吸，长发随车速向后飘扬，发间花饰随输出功率发光，头顶气泡按待命、起步、高速、回收、等灯切换台词；右侧大车速配环形速度弧，下方整瓦功率与时间、电压、里程、电量、续航。
// author: @shaun071212-cell
// authorUrl: https://github.com/shaun071212-cell
// appearance: dark
// brands: all
// screens: all
// entry: drawClaudeChanTheme
// reactive: true
// navigation: true
// mapBackdrop: true
// continuousDynamic: true

// MARK: - Community Theme: Claude 大小姐 (original pure-vector chibi character, Spec v3.2 reactive source)
// Auto-synced to Android Kotlin via `Tools/sync_themes.py`.
// The character is drawn entirely with DashCanvas paths in a 200 x 300 local box (no bitmaps),
// and every animation is derived from the snapshot clock, so frames are reproducible.

private func makeClaudeChanPalette() -> DashThemePalette {
    return DashThemePalette(
        isDark: true,
        bgPrimary: rgba(14.0, 10.0, 9.0),
        surfaceFill: rgba(30.0, 22.0, 19.0),
        surfaceStroke: rgba(255.0, 230.0, 210.0, 0.14),
        trackFill: rgba(74.0, 56.0, 48.0),
        textPrimary: rgba(255.0, 246.0, 236.0),
        textSecondary: rgba(240.0, 222.0, 206.0),
        textMuted: rgba(190.0, 160.0, 140.0),
        accentPrimary: rgba(232.0, 128.0, 76.0),
        accentSecondary: rgba(255.0, 196.0, 120.0),
        accentWarn: rgba(255.0, 150.0, 40.0),
        accentDanger: rgba(255.0, 80.0, 80.0),
        accentRegen: rgba(120.0, 214.0, 140.0)
    )
}

private func ccHairBack() -> DashColor {
    return rgba(196.0, 92.0, 44.0)
}

private func ccHair() -> DashColor {
    return rgba(234.0, 124.0, 66.0)
}

private func ccHairHi() -> DashColor {
    return rgba(255.0, 168.0, 104.0)
}

private func ccSkin() -> DashColor {
    return rgba(255.0, 240.0, 230.0)
}

private func ccCream() -> DashColor {
    return rgba(248.0, 238.0, 224.0)
}

private func ccInk() -> DashColor {
    return rgba(30.0, 22.0, 22.0)
}

/// Rounded flower hair ornament (12 petals) — the character's motif, not a logo.
private func drawCcFlower(canvas: DashCanvas, cx: Double, cy: Double, r: Double, spin: Double, glow: Double) {
    if glow > 0.02 {
        canvas.fillCircle(cx: cx, cy: cy, radius: r * (1.6 + 0.5 * glow), color: rgba(255.0, 170.0, 90.0, 0.10 + 0.25 * glow))
    }
    var i = 0
    while i < 12 {
        let a = spin + toDouble(i) * DASH_PI / 6.0
        let px = cx + dCos(a) * r * 0.62
        let py = cy + dSin(a) * r * 0.62
        canvas.fillCircle(cx: px, cy: py, radius: r * 0.34, color: i % 2 == 0 ? rgba(240.0, 128.0, 60.0) : rgba(226.0, 106.0, 44.0))
        i += 1
    }
    canvas.fillCircle(cx: cx, cy: cy, radius: r * 0.38, color: rgba(255.0, 206.0, 120.0))
    canvas.fillCircle(cx: cx, cy: cy, radius: r * 0.18, color: rgba(196.0, 92.0, 44.0))
}

private func drawCcBow(canvas: DashCanvas, cx: Double, cy: Double, w: Double, color: DashColor) {
    let l = DashPath()
    l.moveTo(cx, cy)
    l.lineTo(cx - w, cy - w * 0.55)
    l.lineTo(cx - w, cy + w * 0.55)
    l.close()
    canvas.fillPath(path: l, color: color)
    let r = DashPath()
    r.moveTo(cx, cy)
    r.lineTo(cx + w, cy - w * 0.55)
    r.lineTo(cx + w, cy + w * 0.55)
    r.close()
    canvas.fillPath(path: r, color: color)
    canvas.fillCircle(cx: cx, cy: cy, radius: w * 0.28, color: color)
}

/// One long side lock as a filled ribbon that bends with `sway`.
private func drawCcLock(canvas: DashCanvas, x0: Double, y0: Double, len: Double, w: Double, sway: Double, color: DashColor) {
    let p = DashPath()
    p.moveTo(x0 - w * 0.5, y0)
    p.quadTo(x0 - w * 0.5 + sway * 0.4, y0 + len * 0.55, x0 + sway, y0 + len)
    p.quadTo(x0 + w * 0.5 + sway * 0.4, y0 + len * 0.55, x0 + w * 0.5, y0)
    p.close()
    canvas.fillPath(path: p, color: color)
}

/// The chibi character in a 200 x 300 local box. `t` = clock seconds.
private func drawClaudeChanCharacter(canvas: DashCanvas, t: Double, speedK: Double, outK: Double, regenK: Double) {
    let sway = dSin(t * 1.7) * (3.0 + 4.0 * speedK)
    let stream = -18.0 * speedK
    let breath = dSin(t * 2.1) * 1.6
    let headY = 94.0 + breath * 0.6

    // Back hair mass + long strands streaming back with speed.
    let back = DashPath()
    back.moveTo(42.0, headY - 20.0)
    back.quadTo(100.0, headY - 86.0, 158.0, headY - 20.0)
    back.quadTo(176.0 + sway * 0.6, headY + 110.0, 168.0 + sway + stream * 0.4, 286.0)
    back.lineTo(32.0 + sway + stream, 286.0)
    back.quadTo(22.0 + sway * 0.6 + stream * 0.5, headY + 110.0, 42.0, headY - 20.0)
    back.close()
    canvas.fillPath(path: back, color: ccHairBack())

    // Dress: capelet, skirt, waist band, sash, hem ruffle.
    let bodyY = breath
    let skirt = DashPath()
    skirt.moveTo(70.0, 196.0 + bodyY)
    skirt.lineTo(130.0, 196.0 + bodyY)
    skirt.quadTo(150.0, 240.0, 166.0, 284.0)
    skirt.lineTo(34.0, 284.0)
    skirt.quadTo(50.0, 240.0, 70.0, 196.0 + bodyY)
    skirt.close()
    canvas.fillPath(path: skirt, color: ccCream())
    let side = DashPath()
    side.moveTo(122.0, 210.0 + bodyY)
    side.quadTo(146.0, 246.0, 160.0, 284.0)
    side.lineTo(138.0, 284.0)
    side.quadTo(128.0, 246.0, 112.0, 212.0 + bodyY)
    side.close()
    canvas.fillPath(path: side, color: rgba(214.0, 104.0, 52.0))
    let darkPanel = DashPath()
    darkPanel.moveTo(74.0, 212.0 + bodyY)
    darkPanel.quadTo(56.0, 250.0, 44.0, 284.0)
    darkPanel.lineTo(60.0, 284.0)
    darkPanel.quadTo(70.0, 250.0, 84.0, 214.0 + bodyY)
    darkPanel.close()
    canvas.fillPath(path: darkPanel, color: ccInk())
    var k = 0
    while k < 9 {
        canvas.fillCircle(cx: 40.0 + toDouble(k) * 15.0, cy: 285.0, radius: 7.5, color: rgba(255.0, 250.0, 242.0))
        k += 1
    }
    let cape = DashPath()
    cape.moveTo(64.0, 160.0 + bodyY)
    cape.lineTo(136.0, 160.0 + bodyY)
    cape.quadTo(150.0, 182.0, 146.0, 198.0 + bodyY)
    cape.lineTo(54.0, 198.0 + bodyY)
    cape.quadTo(50.0, 182.0, 64.0, 160.0 + bodyY)
    cape.close()
    canvas.fillPath(path: cape, color: rgba(255.0, 248.0, 238.0))
    canvas.drawLine(x1: 56.0, y1: 196.0 + bodyY, x2: 144.0, y2: 196.0 + bodyY, color: rgba(214.0, 150.0, 70.0), width: 2.0, cap: DashLineCap.round)
    canvas.fillRect(rect: DashRect(x: 70.0, y: 198.0 + bodyY, width: 60.0, height: 14.0), color: ccInk())
    canvas.fillCircle(cx: 92.0, cy: 205.0 + bodyY, radius: 2.0, color: rgba(214.0, 170.0, 90.0))
    canvas.fillCircle(cx: 108.0, cy: 205.0 + bodyY, radius: 2.0, color: rgba(214.0, 170.0, 90.0))

    // Arm holding a book.
    canvas.fillRect(rect: DashRect(x: 40.0, y: 176.0 + bodyY, width: 30.0, height: 42.0), color: rgba(92.0, 46.0, 30.0))
    canvas.drawLine(x1: 43.0, y1: 179.0 + bodyY, x2: 67.0, y2: 179.0 + bodyY, color: rgba(214.0, 170.0, 90.0), width: 1.6, cap: DashLineCap.round)
    canvas.drawLine(x1: 43.0, y1: 215.0 + bodyY, x2: 67.0, y2: 215.0 + bodyY, color: rgba(214.0, 170.0, 90.0), width: 1.6, cap: DashLineCap.round)
    canvas.fillCircle(cx: 55.0, cy: 197.0 + bodyY, radius: 4.0, color: rgba(214.0, 150.0, 70.0))
    canvas.fillCircle(cx: 68.0, cy: 194.0 + bodyY, radius: 7.0, color: ccSkin())

    // Neck, collar ruffle, collar bow + flower brooch.
    canvas.fillRect(rect: DashRect(x: 92.0, y: 140.0 + bodyY, width: 16.0, height: 22.0), color: ccSkin())
    canvas.fillCircle(cx: 92.0, cy: 160.0 + bodyY, radius: 7.0, color: rgba(255.0, 252.0, 246.0))
    canvas.fillCircle(cx: 108.0, cy: 160.0 + bodyY, radius: 7.0, color: rgba(255.0, 252.0, 246.0))
    drawCcBow(canvas: canvas, cx: 100.0, cy: 168.0 + bodyY, w: 12.0, color: ccInk())
    drawCcFlower(canvas: canvas, cx: 100.0, cy: 166.0 + bodyY, r: 6.0, spin: t * 0.4, glow: 0.0)

    // Face.
    canvas.fillCircle(cx: 100.0, cy: headY, radius: 54.0, color: ccSkin())
    canvas.fillCircle(cx: 72.0, cy: headY + 22.0, radius: 7.5, color: rgba(255.0, 150.0, 150.0, 0.30 + 0.25 * speedK))
    canvas.fillCircle(cx: 128.0, cy: headY + 22.0, radius: 7.5, color: rgba(255.0, 150.0, 150.0, 0.30 + 0.25 * speedK))

    // Eyes: blink every ~4.3 s, squint happily while regenerating.
    let blinkPhase = dRem(t, 4.3)
    let closed = blinkPhase < 0.14 || regenK > 0.35
    var e = 0
    while e < 2 {
        let ex = e == 0 ? 80.0 : 120.0
        let ey = headY + 6.0
        if closed {
            let arc = DashPath()
            arc.moveTo(ex - 9.0, ey + 1.0)
            arc.quadTo(ex, ey - 7.0, ex + 9.0, ey + 1.0)
            canvas.strokePath(path: arc, color: rgba(110.0, 56.0, 36.0), lineWidth: 3.0, cap: DashLineCap.round, join: DashLineJoin.round)
        } else {
            canvas.save()
            canvas.translate(dx: ex, dy: ey)
            canvas.scale(sx: 1.0, sy: 1.32)
            canvas.fillCircle(cx: 0.0, cy: 0.0, radius: 9.5, color: rgba(120.0, 60.0, 36.0))
            canvas.fillCircle(cx: 0.0, cy: 1.5, radius: 6.0, color: rgba(176.0, 96.0, 52.0))
            canvas.restore()
            canvas.fillCircle(cx: ex + 3.0, cy: ey - 5.0, radius: 3.0, color: rgba(255.0, 255.0, 255.0))
            canvas.fillCircle(cx: ex - 3.0, cy: ey + 5.0, radius: 1.4, color: rgba(255.0, 255.0, 255.0, 0.8))
        }
        e += 1
    }
    // Mouth: a calm line at rest, an open smile when pushing hard.
    if outK > 0.55 {
        canvas.fillCircle(cx: 100.0, cy: headY + 28.0, radius: 4.5, color: rgba(170.0, 70.0, 60.0))
    } else {
        let mouth = DashPath()
        mouth.moveTo(94.0, headY + 26.0)
        mouth.quadTo(100.0, headY + 30.0 + 2.0 * speedK, 106.0, headY + 26.0)
        canvas.strokePath(path: mouth, color: rgba(150.0, 70.0, 50.0), lineWidth: 2.2, cap: DashLineCap.round, join: DashLineJoin.round)
    }

    // Front hair: crown + jagged bangs + side locks.
    let bangs = DashPath()
    bangs.moveTo(44.0, headY + 4.0)
    bangs.quadTo(44.0, headY - 62.0, 100.0, headY - 62.0)
    bangs.quadTo(156.0, headY - 62.0, 156.0, headY + 4.0)
    bangs.lineTo(146.0, headY - 12.0)
    bangs.lineTo(136.0, headY - 2.0)
    bangs.lineTo(126.0, headY - 26.0)
    bangs.lineTo(114.0, headY - 6.0)
    bangs.lineTo(102.0, headY - 30.0)
    bangs.lineTo(90.0, headY - 8.0)
    bangs.lineTo(76.0, headY - 26.0)
    bangs.lineTo(64.0, headY - 4.0)
    bangs.lineTo(54.0, headY - 14.0)
    bangs.close()
    canvas.fillPath(path: bangs, color: ccHair())
    let shine = DashPath()
    shine.moveTo(66.0, headY - 40.0)
    shine.quadTo(84.0, headY - 54.0, 104.0, headY - 52.0)
    canvas.strokePath(path: shine, color: rgba(255.0, 200.0, 150.0, 0.55), lineWidth: 3.0, cap: DashLineCap.round, join: DashLineJoin.round)
    drawCcLock(canvas: canvas, x0: 48.0, y0: headY - 4.0, len: 150.0, w: 16.0, sway: sway * 0.8 + stream, color: ccHair())
    drawCcLock(canvas: canvas, x0: 152.0, y0: headY - 4.0, len: 150.0, w: 16.0, sway: sway + stream * 0.6, color: ccHair())
    drawCcLock(canvas: canvas, x0: 150.0, y0: headY - 2.0, len: 120.0, w: 6.0, sway: sway * 1.2 + stream * 0.6, color: ccHairHi())

    // Hair ornament: black ribbon + glowing flower (glows with motor output).
    drawCcBow(canvas: canvas, cx: 150.0, cy: headY - 36.0, w: 12.0, color: ccInk())
    drawCcFlower(canvas: canvas, cx: 142.0, cy: headY - 44.0, r: 15.0, spin: t * 0.5 + outK * t * 2.0, glow: outK)
}

/// Twinkling 4-point sparkles scattered in the hero background.
private func drawCcSparkles(canvas: DashCanvas, rect: DashRect, t: Double, m: DashScaleMetrics) {
    var i = 0
    while i < 14 {
        let hx = hashUnit(i, 3)
        let hy = hashUnit(i, 11)
        let ph = hashUnit(i, 29) * 6.28
        let x = rect.minX + rect.width * hx
        let y = rect.minY + rect.height * hy
        let tw = 0.5 + 0.5 * dSin(t * 1.8 + ph)
        let r = mPx(m, 2.0 + 3.5 * tw)
        let c = rgba(255.0, 200.0, 150.0, 0.12 + 0.45 * tw)
        canvas.drawLine(x1: x - r, y1: y, x2: x + r, y2: y, color: c, width: mLine(m, 1.6), cap: DashLineCap.round)
        canvas.drawLine(x1: x, y1: y - r, x2: x, y2: y + r, color: c, width: mLine(m, 1.6), cap: DashLineCap.round)
        i += 1
    }
}

private func claudeChanLine(s: TelemetrySnapshot, outK: Double, regenK: Double, t: Double) -> String {
    let started = s.speedKmh >= 1.0 || s.maxSpeedKmh >= 1.0
    if !started {
        return dRem(t, 8.0) < 4.0 ? "大小姐待命中～" : "今天去哪儿？"
    }
    if s.speedKmh < 1.0 {
        return "等灯，歇一下～"
    }
    if regenK > 0.35 {
        return "回收能量中～"
    }
    if s.speedKmh >= 45.0 {
        return "太快啦！慢一点！"
    }
    if outK > 0.6 {
        return "全力输出！"
    }
    return "出发喽～"
}

private func drawClaudeChanMetric(
    canvas: DashCanvas, m: DashScaleMetrics, cx: Double, top: Double,
    label: String, value: String, unit: String, color: DashColor, pal: DashThemePalette
) {
    canvas.drawText(
        text: label, x: cx, y: top + mHy(m, 8.0),
        size: mSp(m, 12.5), weight: DashFontWeight.bold, color: pal.accentPrimary, align: DashTextAlign.center
    )
    let line = unit.isEmpty ? value : "\(value) \(unit)"
    canvas.drawText(
        text: line, x: cx, y: top + mHy(m, 32.0),
        size: mSp(m, 23.0), weight: DashFontWeight.heavy, color: color, align: DashTextAlign.center,
        monoDigits: true, glowColor: rgba(0.0, 0.0, 0.0, 0.8)
    )
}

public func drawClaudeChanTheme(
    canvas: DashCanvas,
    powerFX: PowerFXState,
    reactiveFX: ReactiveThemeState,
    s: TelemetrySnapshot
) {
    let ctx = beginReactiveThemeFrame(
        themeKey: "claudechan",
        canvas: canvas,
        state: reactiveFX,
        powerFX: powerFX,
        s: s
    )
    let pal = makeClaudeChanPalette()
    let stage = resolveResponsiveStage(ctx: ctx, policy: UpperLayoutPolicy.expandHeroWhenNoNav)
    let m = ctx.metrics
    let sp = ctx.screen
    let t = ctx.now
    let speedK = dClamp(s.speedKmh / 50.0, 0.0, 1.0)
    let outK = dClamp(ctx.fx.loadOutFrac, 0.0, 1.0)
    let regenK = dClamp(ctx.fx.loadRegenFrac, 0.0, 1.0)

    canvas.fillRect(rect: DashRect(x: 0.0, y: 0.0, width: sp.width, height: sp.height), color: pal.bgPrimary)
    canvas.save()
    canvas.clipOutKeepouts()
    let wr = stage.workRect
    canvas.fillLinearGradient(
        rect: wr, x1: wr.minX, y1: wr.minY, x2: wr.minX, y2: wr.maxY,
        colors: [rgba(40.0, 24.0, 20.0), rgba(14.0, 10.0, 9.0)], locations: [0.0, 1.0]
    )

    let hero = stage.upperHeroSlot.rect
    drawCcSparkles(canvas: canvas, rect: hero, t: t, m: m)

    // Character on the left part of the hero slot, scaled to its height.
    let charH = dMax(mPx(m, 120.0), hero.height * 0.98)
    let scale = charH / 300.0
    let charW = 200.0 * scale
    let charX = hero.minX + dMax(0.0, dMin(hero.width * 0.30 - charW * 0.5, hero.width * 0.06))
    let charY = hero.maxY - charH
    canvas.save()
    canvas.translate(dx: charX, dy: charY)
    canvas.scale(sx: scale, sy: scale)
    drawClaudeChanCharacter(canvas: canvas, t: t, speedK: speedK, outK: outK, regenK: regenK)
    canvas.restore()

    // Mood bubble above-right of the head.
    let line = claudeChanLine(s: s, outK: outK, regenK: regenK, t: t)
    let bubbleW = mWx(m, 150.0)
    let bubbleH = mHy(m, 30.0)
    let bx = dMin(charX + charW * 0.78, hero.maxX - bubbleW - mPx(m, 6.0))
    let by = dMax(hero.minY + mPx(m, 4.0), charY + 6.0 * scale)
    let bob = dSin(t * 2.4) * mPx(m, 1.5)
    // Frameless filled bubble (no stroke, Spec §3.1) with a small tail toward the head.
    let bubble = DashPath()
    bubble.addRoundedRect(DashRect(x: bx, y: by + bob, width: bubbleW, height: bubbleH), bubbleH * 0.5)
    canvas.fillPath(path: bubble, color: rgba(255.0, 246.0, 236.0, 0.94))
    let tail = DashPath()
    tail.moveTo(bx + bubbleH * 0.5, by + bob + bubbleH * 0.7)
    tail.lineTo(bx - bubbleH * 0.25, by + bob + bubbleH * 1.05)
    tail.lineTo(bx + bubbleH * 0.95, by + bob + bubbleH * 0.95)
    tail.close()
    canvas.fillPath(path: tail, color: rgba(255.0, 246.0, 236.0, 0.94))
    canvas.drawText(
        text: line, x: bx + bubbleW * 0.5, y: by + bob + bubbleH * 0.5,
        size: mSp(m, 14.0), weight: DashFontWeight.bold, color: rgba(120.0, 56.0, 30.0), align: DashTextAlign.center
    )

    // Speed on the right part of the hero slot with a ring gauge.
    let gx = hero.minX + hero.width * 0.70
    let gy = hero.midY + mHy(m, 6.0)
    let gr = dMax(mPx(m, 40.0), dMin(hero.height * 0.40, hero.width * 0.22))
    canvas.drawArc(cx: gx, cy: gy, radius: gr, startDeg: 135.0, endDeg: 405.0, color: pal.trackFill, lineWidth: mLine(m, 7.0), cap: DashLineCap.round)
    let frac = dClamp(ctx.fx.speedFrac, 0.0, 1.0)
    if frac > 0.005 {
        let arcCol = regenK > 0.2 ? pal.accentRegen : mixColor(pal.accentPrimary, pal.accentSecondary, outK)
        canvas.drawArc(cx: gx, cy: gy, radius: gr, startDeg: 135.0, endDeg: 135.0 + 270.0 * frac, color: arcCol, lineWidth: mLine(m, 7.0), cap: DashLineCap.round)
    }
    let started = s.speedKmh >= 1.0 || s.maxSpeedKmh >= 1.0
    if started {
        let spStr = "\(iMax(0, roundInt(s.speedKmh)))"
        canvas.drawText(
            text: spStr, x: gx, y: gy - mHy(m, 4.0),
            size: mSp(m, strLen(spStr) >= 3 ? 84.0 : 96.0), weight: DashFontWeight.heavy, color: pal.textPrimary,
            align: DashTextAlign.center, monoDigits: true, glowColor: rgba(0.0, 0.0, 0.0, 0.8)
        )
        canvas.drawText(
            text: "km/h", x: gx, y: gy + gr * 0.62,
            size: mSp(m, 15.0), weight: DashFontWeight.bold, color: pal.textMuted, align: DashTextAlign.center
        )
    } else {
        canvas.drawText(
            text: "READY", x: gx, y: gy,
            size: mSp(m, 36.0), weight: DashFontWeight.heavy, color: pal.accentSecondary,
            align: DashTextAlign.center, glowColor: rgba(0.0, 0.0, 0.0, 0.8)
        )
    }

    // Navigation viewport (collapses to zero pixels when not navigating).
    drawNavViewportWidget(
        canvas: canvas,
        slot: stage.navSlot,
        slideOffsetX: stage.navSlideOffsetX,
        ctx: ctx,
        pal: pal,
        frameStyle: NavFrameStyle.seamlessVignette
    )

    // Shared motor power (integer W) <-> longitudinal G readout.
    drawSharedLoadReadoutWidget(canvas: canvas, slot: stage.midLoadSlot, ctx: ctx, pal: pal, skew: 0.0, showSubtitle: false)

    // Bottom row: clock, voltage, trip, battery, range, with compact frameless tire pressure above.
    let bx0 = stage.lowerLeftSlot.rect.minX
    let bx1 = stage.lowerRightSlot.rect.maxX
    let span = dMax(120.0, bx1 - bx0)
    var rowTop = stage.lowerLeftSlot.rect.minY + mHy(m, 6.0)
    if hasPriorityTirePressure(ctx) {
        let tpW = dMin(span, mWx(m, 300.0))
        let tpRect = DashRect(x: bx0 + (span - tpW) * 0.5, y: rowTop, width: tpW, height: mHy(m, 24.0))
        drawTirePressureWidget(canvas: canvas, rect: tpRect, ctx: ctx, pal: pal, showFrame: false)
        rowTop += mHy(m, 28.0)
    }
    let bat = ctx.battery
    let hasVolt = bat.voltageVolts != nil
    let hasPct = bat.percent != nil
    let hasRange = s.vehicleRangeKm != nil
    var n = 2
    if hasVolt {
        n += 1
    }
    if hasPct {
        n += 1
    }
    if hasRange {
        n += 1
    }
    var idx = 0
    let clock = formatSingleMetric(kind: MetricKind.clock, ctx: ctx, pal: pal)
    drawClaudeChanMetric(canvas: canvas, m: m, cx: bx0 + span * (toDouble(idx) + 0.5) / toDouble(n), top: rowTop, label: clock.label, value: clock.value, unit: clock.unit, color: pal.textPrimary, pal: pal)
    idx += 1
    if hasVolt {
        let v = formatSingleMetric(kind: MetricKind.batteryVoltage, ctx: ctx, pal: pal)
        drawClaudeChanMetric(canvas: canvas, m: m, cx: bx0 + span * (toDouble(idx) + 0.5) / toDouble(n), top: rowTop, label: v.label, value: v.value + v.unit, unit: "", color: pal.textPrimary, pal: pal)
        idx += 1
    }
    let trip = formatSingleMetric(kind: MetricKind.tripDistance, ctx: ctx, pal: pal)
    drawClaudeChanMetric(canvas: canvas, m: m, cx: bx0 + span * (toDouble(idx) + 0.5) / toDouble(n), top: rowTop, label: trip.label, value: trip.value, unit: trip.unit, color: pal.textPrimary, pal: pal)
    idx += 1
    if hasPct {
        let b = formatSingleMetric(kind: MetricKind.vehicleBattery, ctx: ctx, pal: pal)
        drawClaudeChanMetric(canvas: canvas, m: m, cx: bx0 + span * (toDouble(idx) + 0.5) / toDouble(n), top: rowTop, label: b.label, value: b.value, unit: b.unit, color: b.color, pal: pal)
        idx += 1
    }
    if hasRange {
        let r = formatSingleMetric(kind: MetricKind.vehicleRange, ctx: ctx, pal: pal)
        drawClaudeChanMetric(canvas: canvas, m: m, cx: bx0 + span * (toDouble(idx) + 0.5) / toDouble(n), top: rowTop, label: r.label, value: r.value, unit: r.unit, color: pal.textPrimary, pal: pal)
        idx += 1
    }

    canvas.restore()
}
