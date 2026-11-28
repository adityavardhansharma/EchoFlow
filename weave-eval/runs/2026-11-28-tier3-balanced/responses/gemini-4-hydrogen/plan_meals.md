Here is a balanced 7-day vegetarian meal plan with breakfast, lunch, and dinner for each day.

```weave
@weave 1 id: plan_meals title: "Weekly Vegetarian Meal Plan"
$day = "Mon"
root = Card(gap: m) [
  Title("Weekly Vegetarian Meal Plan", subtitle: "3 balanced meals a day", icon: "restaurant_menu"),
  Chips($day, options: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"], scroll: true),
  List(dayMeals, render: m => Item(m.meal, subtitle: m.dish, lead: Icon(m.icon, tone: primary)))
]
week = [
  {day: "Mon", b: "Oats porridge with banana & almonds", l: "Rajma chawal with cucumber raita", d: "Palak paneer, 2 rotis & salad"},
  {day: "Tue", b: "Moong dal chilla with mint chutney", l: "Veg pulao with boondi raita", d: "Mixed veg stir-fry & dal tadka with roti"},
  {day: "Wed", b: "Poha with peanuts, peas & lemon", l: "Chole with jeera rice & onion salad", d: "Lauki kofta curry & 2 phulkas"},
  {day: "Thu", b: "Idli sambar with coconut chutney", l: "Toor dal, bhindi masala & rice", d: "Paneer tikka wrap & roasted tomato soup"},
  {day: "Fri", b: "Vegetable upma & Greek yogurt", l: "Kadhi pakora with steamed rice", d: "Aloo gobi, whole wheat roti & sprouts"},
  {day: "Sat", b: "Besan cheela with paneer stuffing", l: "Masala dosa with sambar", d: "Mushroom matar, jeera rice & kachumber"},
  {day: "Sun", b: "Aloo paratha with curd & pickle", l: "Veg biryani with mirchi salan & raita", d: "Light moong khichdi with roasted papad"}
]
cur = find(week, w => w.day == $day)
dayMeals = [
  {meal: "Breakfast", dish: cur.b, icon: "free_breakfast"},
  {meal: "Lunch", dish: cur.l, icon: "lunch_dining"},
  {meal: "Dinner", dish: cur.d, icon: "dinner_dining"}
]
on change($day) -> !haptic(tick)
```
