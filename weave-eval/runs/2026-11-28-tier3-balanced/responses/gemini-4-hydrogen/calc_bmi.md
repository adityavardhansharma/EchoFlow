Here is an interactive BMI calculator where you can adjust your weight and height.

```weave
@weave 1 id: bmi_calc title: "BMI Calculator"
$weight = 70
$height = 170
root = Card(gap: m) [
  Title("BMI Calculator", subtitle: "Body Mass Index for adults", icon: "monitor_weight"),
  Slider($weight, min: 30, max: 160, step: 0.5, label: "Weight", suffix: " kg"),
  Slider($height, min: 120, max: 220, step: 1, label: "Height", suffix: " cm"),
  Stat [
    Metric("Your BMI", bmiVal, format: dec(1), tone: catTone),
    Metric("Healthy range", "18.5 – 24.9", tone: neutral)
  ],
  Callout(catAdvice, kind: catKind, title: "Category: {catLabel}"),
  Progress(clamp((bmiVal - 12) / 28, 0, 1), kind: linear, label: "BMI scale (12 to 40)", tone: catTone)
]
bmiVal = $weight / pow($height / 100, 2)
catLabel = bmiVal < 18.5 ? "Underweight" : bmiVal < 25 ? "Normal weight" : bmiVal < 30 ? "Overweight" : "Obese"
catTone = bmiVal < 18.5 ? warning : bmiVal < 25 ? success : bmiVal < 30 ? warning : error
catKind = bmiVal < 18.5 ? warning : bmiVal < 25 ? success : bmiVal < 30 ? warning : error
catAdvice = "Healthy weight for {$height} cm is {round(18.5 * pow($height / 100, 2), 1)}–{round(24.9 * pow($height / 100, 2), 1)} kg."
on change($weight) -> !haptic(tick)
on change($height) -> !haptic(tick)
```
