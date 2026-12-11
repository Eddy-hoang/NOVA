"""Deterministic paragraph/sentence chunker with sentence-aligned overlap."""

from __future__ import annotations

import re
from dataclasses import dataclass

_PARAGRAPH_SPLIT = re.compile(r"\n\s*\n+")
_SENTENCE_SPLIT = re.compile(r"(?<=[.!?…])\s+")


@dataclass(frozen=True)
class TextChunk:
    index: int
    text: str


def _hard_split(text: str, max_chars: int) -> list[str]:
    """Split an over-long sentence on word boundaries (and char boundaries for unbroken tokens)."""
    parts: list[str] = []
    current = ""
    for word in text.split():
        while len(word) > max_chars:
            if current:
                parts.append(current)
                current = ""
            parts.append(word[:max_chars])
            word = word[max_chars:]
        candidate = f"{current} {word}".strip()
        if len(candidate) > max_chars:
            parts.append(current)
            current = word
        else:
            current = candidate
    if current:
        parts.append(current)
    return parts


def _units(text: str, max_chars: int) -> list[str]:
    units: list[str] = []
    for paragraph in _PARAGRAPH_SPLIT.split(text.replace("\r\n", "\n").replace("\r", "\n")):
        paragraph = " ".join(paragraph.split())
        if not paragraph:
            continue
        for sentence in _SENTENCE_SPLIT.split(paragraph):
            sentence = sentence.strip()
            if not sentence:
                continue
            if len(sentence) > max_chars:
                units.extend(_hard_split(sentence, max_chars))
            else:
                units.append(sentence)
    return units


def chunk_text(text: str, max_chars: int = 800, overlap_chars: int = 120) -> list[TextChunk]:
    """Pack sentences into chunks of at most ``max_chars``; repeat trailing sentences as overlap.

    Pure function: identical input always yields identical chunks.
    """
    if max_chars < 50:
        raise ValueError("max_chars must be >= 50")
    overlap_chars = max(0, min(overlap_chars, max_chars // 2))
    units = _units(text, max_chars)
    chunks: list[TextChunk] = []
    current: list[str] = []
    new_in_current = 0  # units in `current` that are not carried-over overlap

    def flush() -> list[str]:
        chunks.append(TextChunk(index=len(chunks), text=" ".join(current)))
        carry: list[str] = []
        total = 0
        for unit in reversed(current):
            if total + len(unit) + (1 if carry else 0) > overlap_chars:
                break
            carry.insert(0, unit)
            total += len(unit) + 1
        # never carry the whole chunk: guarantee forward progress
        return carry if len(carry) < len(current) else []

    for unit in units:
        projected = len(" ".join([*current, unit]))
        if current and projected > max_chars:
            if new_in_current > 0:
                carry = flush()
            else:  # only overlap present (should not happen) -> drop it
                carry = []
            current = carry
            new_in_current = 0
            if current and len(" ".join([*current, unit])) > max_chars:
                current = []
        current.append(unit)
        new_in_current += 1
    if current and new_in_current > 0:
        chunks.append(TextChunk(index=len(chunks), text=" ".join(current)))
    return chunks
