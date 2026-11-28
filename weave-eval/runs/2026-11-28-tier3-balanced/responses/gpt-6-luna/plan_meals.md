Here’s a simple vegetarian week with three meals a day. Swap ingredients to suit your tastes and dietary needs.

```weave
@weave 1 id: vegetarian_meals title: "Vegetarian week"
$day = 0
root = Column(gap: m) [
  Segmented($day, options: [0, 1, 2, 3, 4, 5, 6], labels: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]),
  Tabs($day, labels: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]) [
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Oats with banana and nuts"), Item(title: "Lunch", subtitle: "Chickpea and vegetable curry with rice"), Item(title: "Dinner", subtitle: "Roasted vegetables with lentils")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Yogurt, fruit and granola"), Item(title: "Lunch", subtitle: "Paneer or tofu wrap with salad"), Item(title: "Dinner", subtitle: "Tomato pasta with beans")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Vegetable poha"), Item(title: "Lunch", subtitle: "Lentil soup and whole-grain bread"), Item(title: "Dinner", subtitle: "Tofu stir-fry with rice")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Peanut butter toast and fruit"), Item(title: "Lunch", subtitle: "Rajma with rice and salad"), Item(title: "Dinner", subtitle: "Vegetable omelette or besan chilla")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Idli with sambar"), Item(title: "Lunch", subtitle: "Quinoa or grain bowl with beans"), Item(title: "Dinner", subtitle: "Vegetable khichdi with yogurt")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Smoothie with oats and seeds"), Item(title: "Lunch", subtitle: "Falafel or hummus pita"), Item(title: "Dinner", subtitle: "Stuffed peppers with lentils")],
    Column(gap: s) [Item(title: "Breakfast", subtitle: "Besan chilla with chutney"), Item(title: "Lunch", subtitle: "Vegetable pulao with raita"), Item(title: "Dinner", subtitle: "Spinach and paneer or tofu with roti")]
  ]
]
```
