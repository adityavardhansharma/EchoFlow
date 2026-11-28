Here is a varied 7-day vegetarian meal plan with breakfast, lunch, and dinner for each day.

```weave
@weave 1 id: plan_meals title: "Weekly Vegetarian Meal Plan"
root = Card(gap: m) [
  Title("Weekly Vegetarian Meal Plan", subtitle: "3 balanced meals a day across 7 days", icon: "restaurant"),
  List(meals, render: d => Item("{d.day} — Lunch: {d.lunch}", overline: "Breakfast: {d.breakfast}", subtitle: "Dinner: {d.dinner}")),
  Callout("Soak chickpeas/rajma overnight twice a week and prep extra grains to cut weekday cooking time.", kind: tip, title: "Prep Tip")
]
meals = [
  {day: "Monday", breakfast: "Vegetable poha & spiced chai", lunch: "Rajma chawal & cucumber raita", dinner: "Palak paneer with 2 whole-wheat rotis"},
  {day: "Tuesday", breakfast: "Oats with banana, chia & almonds", lunch: "Chana masala & jeera rice", dinner: "Tofu & veggie stir-fry with noodles"},
  {day: "Wednesday", breakfast: "Moong dal chilla with mint chutney", lunch: "Mixed veg pulao & boondi raita", dinner: "Lentil soup, garlic bread & green salad"},
  {day: "Thursday", breakfast: "Idli with sambar & coconut chutney", lunch: "Paneer bhurji wrap & roasted veggies", dinner: "Moong dal khichdi with kadhi"},
  {day: "Friday", breakfast: "Besan toast & fruit bowl", lunch: "Aloo gobi, dal tadka & rotis", dinner: "Whole-wheat pasta in arrabbiata sauce"},
  {day: "Saturday", breakfast: "Aloo paratha with curd & pickle", lunch: "Chickpea & quinoa Mediterranean bowl", dinner: "Veg biryani with mirchi ka salan"},
  {day: "Sunday", breakfast: "Masala dosa & filter coffee", lunch: "Chole bhature or kulcha & lassi", dinner: "Stuffed bell peppers with tomato soup"}
]
```

Each day pairs plant-based proteins (lentils, chickpeas, paneer, tofu, or yogurt) with whole grains and vegetables so meals stay filling and easy to rotate.
