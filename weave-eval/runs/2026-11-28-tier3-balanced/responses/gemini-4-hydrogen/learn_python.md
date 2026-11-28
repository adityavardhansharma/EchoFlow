Here are 6 interactive flashcards for common Python list methods—tap a card to flip it and swipe to move through the deck.

```weave
@weave 1 id: learn_python title: "Python List Methods"
$card = 0
root = Card(gap: m) [
  Title("Python List Methods", subtitle: "Tap a card to flip · Swipe for next ({$card + 1}/6)", icon: "code"),
  Pager($card, dots: true) [
    flashcard("list.append(x)", "Adds a single item x to the end of the list in place.", "nums = [1, 2]\nnums.append(3)  # [1, 2, 3]", "Returns None"),
    flashcard("list.extend(iter)", "Appends all items from another iterable (like a list) to the end.", "a = [1, 2]\na.extend([3, 4])  # [1, 2, 3, 4]", "Returns None"),
    flashcard("list.insert(i, x)", "Inserts item x before index i, shifting later items right.", "a = ['a', 'c']\na.insert(1, 'b')  # ['a', 'b', 'c']", "Returns None"),
    flashcard("list.pop(i=-1)", "Removes and returns the item at index i (last item by default).", "a = [10, 20, 30]\nx = a.pop()  # x=30, a=[10, 20]", "Returns removed item"),
    flashcard("list.remove(x)", "Removes the first item equal to x; raises ValueError if missing.", "a = [1, 2, 3, 2]\na.remove(2)  # [1, 3, 2]", "Returns None"),
    flashcard("list.sort()", "Sorts the list in place in ascending order (use reverse=True for descending).", "a = [3, 1, 2]\na.sort()  # [1, 2, 3]", "Returns None")
  ]
]
fn flashcard(method, desc, ex, ret) = Flip(back: Surface(tone: primary, emphasis: low, pad: l, shape: m) [
  Column(gap: s) [
    Row(justify: between) [
      Text(method, style: titleMedium, tone: primary),
      Badge(ret, tone: secondary)
    ],
    Text(desc, style: bodyMedium),
    Code(ex, lang: "python")
  ]
]) [
  Card(style: elevated, pad: xl, gap: s) [
    Text("Method", style: labelSmall, tone: muted),
    Text(method, style: headlineSmall, tone: primary),
    Text("Tap to see what it does and an example", style: bodySmall, tone: muted)
  ]
]
on change($card) -> !haptic(tick)
```
