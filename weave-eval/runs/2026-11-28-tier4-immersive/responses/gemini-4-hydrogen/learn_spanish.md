Here are 8 everyday Spanish greetings to practise—tap any card to reveal the English meaning and usage note.

```weave
@weave 1 id: learn_spanish title: "Spanish greetings"
$deck = {}
cards = [
  {front: "Hola", back: "Hello / Hi — universal greeting at any time of day."},
  {front: "Buenos días", back: "Good morning — used until around noon."},
  {front: "Buenas tardes", back: "Good afternoon — used from noon until sunset."},
  {front: "Buenas noches", back: "Good evening / Good night — greeting or farewell at night."},
  {front: "¿Cómo estás?", back: "How are you? (informal, to a friend or peer)."},
  {front: "¿Qué tal?", back: "How's it going? / What's up? (casual)."},
  {front: "Mucho gusto", back: "Nice to meet you — used when introduced to someone."},
  {front: "Hasta luego", back: "See you later — common friendly goodbye."}
]
root = Card(gap: m, enter: fade) [
  Title("Spanish greetings", subtitle: "8 flashcards", icon: "translate"),
  Flashcards($deck, cards: cards, spaced: true)
]
```
