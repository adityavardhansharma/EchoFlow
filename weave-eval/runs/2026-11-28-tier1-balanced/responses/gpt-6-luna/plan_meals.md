Here’s a varied vegetarian meal plan for seven days. Adjust portions and ingredients to your preferences.

```weave
@weave 1 id: weekly_meals title: "Vegetarian week"
root = Column(gap: s, scroll: true) [
  List(days, render: auto, divider: true)
]
days = [
  {title: "Monday", subtitle: "Breakfast: Oats with fruit · Lunch: Dal, rice and salad · Dinner: Vegetable pulao with raita"},
  {title: "Tuesday", subtitle: "Breakfast: Idli and sambar · Lunch: Chole with roti · Dinner: Paneer and vegetables with rice"},
  {title: "Wednesday", subtitle: "Breakfast: Poha with peas · Lunch: Rajma, rice and salad · Dinner: Vegetable soup with grilled cheese sandwich"},
  {title: "Thursday", subtitle: "Breakfast: Yogurt, fruit and nuts · Lunch: Mixed vegetable curry with roti · Dinner: Dosa with sambar"},
  {title: "Friday", subtitle: "Breakfast: Besan chilla · Lunch: Lemon rice with vegetables · Dinner: Dal khichdi with yogurt"},
  {title: "Saturday", subtitle: "Breakfast: Upma · Lunch: Palak paneer with roti · Dinner: Bean and vegetable tacos"},
  {title: "Sunday", subtitle: "Breakfast: Paratha with yogurt · Lunch: Vegetable biryani with raita · Dinner: Tomato soup and chickpea salad"}
]
```
