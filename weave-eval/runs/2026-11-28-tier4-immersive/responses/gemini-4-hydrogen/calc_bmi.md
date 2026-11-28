Here is an interactive BMI calculator where you can adjust your weight and height to see your BMI and healthy weight range.

```weave
@weave 1 id: bmi_calc title: "BMI calculator"
$weight = 70
$height = 170
root = Card(gap: m, enter: fade) [
  Title("BMI calculator", subtitle: "Body Mass Index", icon: "monitor_weight"),
  Slider($weight, min: 30, max: 150, step: 0.5, label: "Weight", suffix: " kg", format: dec(1)),
  Slider($height, min: 120, max: 220, step: 1, label: "Height", suffix: " cm", format: int),
  Row(justify: between, align: center) [
    Metric("Your BMI", bmiVal, format: dec(1), tone: catTone, size: l),
    Badge(category, tone: catTone)
  ],
  Gauge(bmiVal, min: 10, max: 40, label: "BMI scale", format: dec(1)),
  Callout("Healthy weight for {$height | int} cm is {minHealthy | dec(1)}–{maxHealthy | dec(1)} kg.", kind: info)
]
bmiVal = $weight / pow($height / 100, 2)
minHealthy = 18.5 * pow($height / 100, 2)
maxHealthy = 24.9 * pow($height / 100, 2)
category = bmiVal < 18.5 ? "Underweight" : (bmiVal < 25 ? "Normal" : (bmiVal < 30 ? "Overweight" : "Obese"))
catTone = bmiVal < 18.5 ? info : (bmiVal < 25 ? success : (bmiVal < 30 ? warning : error))
on change($weight) -> !haptic(tick)
on change($height) -> !haptic(tick)
```
