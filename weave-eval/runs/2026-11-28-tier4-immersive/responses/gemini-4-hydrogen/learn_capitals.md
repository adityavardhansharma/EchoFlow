Test your knowledge of Indian state capitals by filling in each blank below.

```weave
@weave 1 id: learn_capitals title: "Indian state capitals"
$blanks = {}
root = Card(gap: m, enter: fade) [
  Title("Capitals of 5 Indian states", subtitle: "Fill in the missing city names", icon: "map"),
  Blanks($blanks, text: "1. The capital of Maharashtra is [Mumbai].\n2. The capital of Rajasthan is [Jaipur].\n3. The capital of Tamil Nadu is [Chennai].\n4. The capital of Karnataka is [Bengaluru].\n5. The capital of West Bengal is [Kolkata]."),
  Button("Reset", variant: outlined, icon: "refresh", onTap: [!set($blanks, {}), !haptic(click)])
]
```
