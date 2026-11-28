Here are 8 interactive flashcards for common Spanish greetings—tap any card to flip it and swipe through the deck.

```weave
@weave 1 id: learn_spanish title: "Spanish Greetings"
$card = 0
root = Card(gap: m) [
  Title("Spanish Greetings", subtitle: "Tap a card to flip · Swipe for next ({$card + 1}/8)", icon: "translate"),
  Pager($card, dots: true) [
    greeting("Hola", "OH-lah", "Hello / Hi", "Casual or formal greeting used any time of day."),
    greeting("Buenos días", "BWEH-nos DEE-ahs", "Good morning", "Used from morning until around noon."),
    greeting("Buenas tardes", "BWEH-nahs TAR-dehs", "Good afternoon", "Used from midday until sunset."),
    greeting("Buenas noches", "BWEH-nahs NO-chehs", "Good evening / Good night", "Used both as a greeting at night and when saying goodbye."),
    greeting("¿Cómo estás?", "KO-mo ehs-TAHS", "How are you? (informal)", "Use '¿Cómo está usted?' for formal situations."),
    greeting("¿Qué tal?", "keh TAHL", "How's it going?", "Friendly, casual check-in with friends or peers."),
    greeting("Mucho gusto", "MOO-cho GOO-sto", "Nice to meet you", "Said right after introducing yourself."),
    greeting("¡Hasta luego!", "AHS-tah LWEH-go", "See you later!", "Common polite farewell when you expect to meet again.")
  ]
]
fn greeting(es, pron, en, note) = Flip(back: Surface(tone: primary, emphasis: low, pad: l, shape: m) [
  Column(gap: s) [
    Text("English meaning", style: labelSmall, tone: primary),
    Text(en, style: titleLarge, tone: primary),
    Text(note, style: bodyMedium)
  ]
]) [
  Card(style: elevated, pad: xl, gap: s) [
    Text("Spanish", style: labelSmall, tone: muted),
    Text(es, style: headlineSmall, tone: primary),
    Text("Pronounced: {pron}", style: bodyMedium, tone: secondary),
    Text("Tap to reveal meaning", style: labelSmall, tone: muted)
  ]
]
on change($card) -> !haptic(tick)
```
