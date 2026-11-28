Enter your weight and height to calculate your BMI.

```weave
@weave 1 id: bmi_calc title: "BMI calculator"
$weight = 70
$height = 170
root = Card(gap: m) [
  Title("BMI calculator", subtitle: "Using weight in kg and height in cm"),
  NumberField($weight, label: "Weight", suffix: "kg", min: 1),
  NumberField($height, label: "Height", suffix: "cm", min: 1),
  Stat [Metric("BMI", bmi($weight, $height / 100), format: num(1), tone: primary)]
]
```
