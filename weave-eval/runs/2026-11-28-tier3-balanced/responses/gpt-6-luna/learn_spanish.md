Tap each card to practise eight everyday Spanish greetings.

```weave
@weave 1 id: spanish_greetings title: "Spanish greetings"
root = Column(gap: m) [
  Grid(cols: 2, gap: m) [
    Flip(back: Text("Hello / good morning")) [Text("¡Hola! / ¡Buenos días!")],
    Flip(back: Text("Good afternoon")) [Text("¡Buenas tardes!")],
    Flip(back: Text("Good evening / night")) [Text("¡Buenas noches!")],
    Flip(back: Text("How are you? (informal)")) [Text("¿Cómo estás?")],
    Flip(back: Text("How are you? (formal)")) [Text("¿Cómo está usted?")],
    Flip(back: Text("Nice to meet you")) [Text("¡Mucho gusto!")],
    Flip(back: Text("Goodbye")) [Text("¡Adiós!")],
    Flip(back: Text("See you later")) [Text("¡Hasta luego!")]
  ]
]
```
