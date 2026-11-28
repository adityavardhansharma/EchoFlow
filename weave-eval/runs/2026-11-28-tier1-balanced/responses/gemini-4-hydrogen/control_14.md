The simplest and most common way in Python is string slicing with a step of `-1`:

```python
text = "hello"
reversed_text = text[::-1]  # "olleh"
```

You can also use `"".join(reversed(text))` if you prefer something more explicit.
