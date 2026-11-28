Here is an interactive comparison of the three credit cards—slide your monthly spend to see which card earns the most cashback.

```weave
@weave 1 id: cmp_cards title: "Credit card cashback"
$spend = 25000
root = Card(gap: m, enter: fade) [
  Title("Credit card cashback", subtitle: "Monthly spend: {$spend | inr}", icon: "credit_card"),
  Slider($spend, min: 5000, max: 100000, step: 1000, label: "Monthly spend", format: inr),
  Stat [
    Metric("Card A (1%)", cbA, format: inr, tone: best == "A" ? success : neutral),
    Metric("Card B (2%, max ₹500)", cbB, format: inr, tone: best == "B" ? success : neutral),
    Metric("Card C (1.5%)", cbC, format: inr, tone: best == "C" ? success : neutral)
  ],
  BarChart(rows, x: "card", y: "cashback", h: s),
  Callout("Card {best} wins at this spend with {bestVal | inr}/month ({bestVal * 12 | inr}/year).", kind: success)
]
cbA = $spend * 0.01
cbB = min($spend * 0.02, 500)
cbC = $spend * 0.015
bestVal = max(cbA, max(cbB, cbC))
best = cbB >= cbC and cbB >= cbA ? "B" : (cbC >= cbA ? "C" : "A")
rows = [
  {card: "Card A (1%)", cashback: round(cbA, 0)},
  {card: "Card B (2% cap)", cashback: round(cbB, 0)},
  {card: "Card C (1.5%)", cashback: round(cbC, 0)}
]
on change($spend) -> !haptic(tick)
```
