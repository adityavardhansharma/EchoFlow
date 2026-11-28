Adjust your measurements to see your BMI.
```weave
@weave 1 id: bmi title: "BMI calculator"
$weight = 70
$height = 170
root = Card(gap: m) [
  Slider($weight, min: 30, max: 200, step: 1, label: "Weight", suffix: " kg"),
  Slider($height, min: 100, max: 220, step: 1, label: "Height", suffix: " cm"),
  Metric("BMI", $weight / (($height / 100) * ($height / 100)), format: dec(1), size: l),
  Text("Adult BMI categories: under 18.5 underweight; 18.5–24.9 healthy range; 25–29.9 overweight; 30 or above obesity.", style: bodySmall, tone: secondary)
]
```
