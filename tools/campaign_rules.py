"""Shared predicates for the campaign fields used by the game and offline tools."""


def t3_accepts(task, word):
    return len(word) >= task['minLength'] and word not in task.get('excludedWords', ())


def valid_exclusions(values, answers):
    """Answers are canonical, buildable dictionary words other than the source."""
    return (isinstance(values, list) and all(isinstance(word, str) and word in answers for word in values)
            and len(set(values)) == len(values))
