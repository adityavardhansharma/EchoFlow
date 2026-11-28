Here is a comparison of the three credit cards across different monthly spend levels.

```weave
@weave 1 id: cmp_cards title: "Credit Card Cashback"
$spend = 25000
root = Card(gap: m) [
  Title("Credit Card Cashback", subtitle: "Card B caps 2% cashback at ₹500/month", icon: "credit_card"),
  Slider($spend, min: 5000, max: 100000, step: 1000, label: "Monthly spend", format: inr),
  Stat [
    Metric("Card A (1%)", cbA, format: inr, tone: neutral),
    Metric("Card B (2% cap)", cbB, format: inr, tone: secondary),
    Metric("Card C (1.5%)", cbC, format: inr, tone: primary)
  ],
  BarChart(chartData, x: "card", y: "cashback", h: m),
  Callout("Best at {$spend | inr}/mo: **{bestCard}** ({bestVal * 12 | inr}/year)", kind: tip)
]
cbA = $spend * 0.01
cbB = min($spend * 0.02, 500)
cbC = $spend * 0.015
chartData = [
  {card: "Card A (1%)", cashback: cbA},
  {card: "Card B (2% cap)", cashback: cbB},
  {card: "Card C (1.5%)", cashback: cbC}
]
bestVal = max(cbA, max(cbB, cbC))
bestCard = cbB >= cbC and cbB >= cbA ? "Card B" : cbC >= cbA ? "Card C" : "Card A"
on change($spend) -> !haptic(tick)
```
