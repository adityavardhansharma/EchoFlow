Tap each flashcard to flip between the Python list method and what it does.

```weave
@weave 1 id: learn_python title: "Python list methods"
$deck = {}
cards = [
  {front: "list.append(x)", back: "Adds a single item x to the end of the list in place."},
  {front: "list.extend(iterable)", back: "Appends all items from another list or iterable to the end."},
  {front: "list.insert(i, x)", back: "Inserts item x at index i, shifting later items right."},
  {front: "list.pop(i)", back: "Removes and returns the item at index i (default: last item)."},
  {front: "list.remove(x)", back: "Removes the first occurrence of value x (raises ValueError if missing)."},
  {front: "list.sort()", back: "Sorts the list in place in ascending order (use reverse=True for descending)."}
]
root = Card(gap: m, enter: fade) [
  Title("Python list methods", subtitle: "6 essential flashcards", icon: "code"),
  Flashcards($deck, cards: cards, spaced: true)
]
```
