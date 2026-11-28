Here is an interactive packing checklist for a 5-day beach trip that you can tick off as you pack.

```weave
@weave 1 id: plan_packing title: "5-Day Beach Trip Packing"
$p0 = false
$p1 = false
$p2 = false
$p3 = false
$p4 = false
$p5 = false
$p6 = false
$p7 = false
$p8 = false
$p9 = false
$p10 = false
$p11 = false
root = Card(gap: m) [
  Title("Beach Trip Packing List", subtitle: "5 days · Tick items as you pack", icon: "beach_access"),
  Stat [
    Metric("Packed", "{packed} / 12", tone: packed == 12 ? success : primary),
    Metric("Left to pack", 12 - packed, format: int, tone: neutral)
  ],
  Progress(packed / 12, kind: linear, showValue: true, tone: packed == 12 ? success : primary),
  Section(title: "Clothing") [
    Check($p0, label: "5 breathable T-shirts / tops"),
    Check($p1, label: "3 pairs of shorts & 2 evening outfits"),
    Check($p2, label: "2 swimsuits + 1 light cover-up"),
    Check($p3, label: "Flip-flops & comfortable walking sandals")
  ],
  Section(title: "Beach & Sun") [
    Check($p4, label: "SPF 50+ sunscreen & lip balm"),
    Check($p5, label: "Sunglasses & wide-brim hat / cap"),
    Check($p6, label: "Quick-dry beach towel & tote bag"),
    Check($p7, label: "Waterproof phone pouch")
  ],
  Section(title: "Toiletries & Essentials") [
    Check($p8, label: "Toothbrush, toiletries & aloe vera gel"),
    Check($p9, label: "Reusable water bottle"),
    Check($p10, label: "Phone charger, power bank & adapter"),
    Check($p11, label: "ID, travel tickets & basic first-aid")
  ],
  Button("Uncheck all", variant: outlined, icon: "refresh", onTap: [!set($p0, false), !set($p1, false), !set($p2, false), !set($p3, false), !set($p4, false), !set($p5, false), !set($p6, false), !set($p7, false), !set($p8, false), !set($p9, false), !set($p10, false), !set($p11, false)])
]
packed = ($p0 ? 1 : 0) + ($p1 ? 1 : 0) + ($p2 ? 1 : 0) + ($p3 ? 1 : 0) + ($p4 ? 1 : 0) + ($p5 ? 1 : 0) + ($p6 ? 1 : 0) + ($p7 ? 1 : 0) + ($p8 ? 1 : 0) + ($p9 ? 1 : 0) + ($p10 ? 1 : 0) + ($p11 ? 1 : 0)
on change(packed) -> !if(packed == 12, [!confetti, !haptic(confirm)], !haptic(tick))
```
