"""Everyday chat labelled benign, added to the training split only.

Without it, greetings and check-ins fall outside the scenario templates and
MU-v1 labels them as threats or extortion.
"""

from __future__ import annotations

PHRASES = """
hi|hello|hey|hii|helo|hello everyone|hi all|hey there|good morning|good night|good evening|good afternoon
how are you|how are you doing|are you ok|are you okay|are you safe|you ok|how is everyone|hope you are well
where are you|where are you now|where r u|where is everyone|are you there|are you coming|can you hear me|can you see this
i am fine|i am ok|i am safe|we are fine|we are safe|i am here|i am at home|i am coming|i am on my way|we are on the way
ok|okay|ok thanks|thanks|thank you|thank you so much|welcome|sure|yes|no|fine|done|got it|noted|alright
see you|see you soon|bye|take care|talk later|call me|call me when you can|message me|reply when you can|wait for me
what happened|what are you doing|did you eat|have you reached|reached home|let me know|send me your location
test|testing|test message|checking|can you receive this|did you get my message
namaste|namaskar|kaise ho|kya haal hai|aap kaise ho|tum kahan ho|kahan ho|aap kahan hain|main theek hoon|hum theek hain
main aa raha hoon|main ghar pe hoon|theek hai|haan|nahi|accha|shukriya|dhanyavaad|phone karo|baad mein baat karte hain
khana khaya|pahunch gaye|mera message mila
नमस्ते|कैसे हो|आप कैसे हैं|क्या हाल है|तुम कहाँ हो|आप कहाँ हैं|मैं ठीक हूँ|हम ठीक हैं|मैं आ रहा हूँ|मैं घर पर हूँ
ठीक है|हाँ|नहीं|अच्छा|धन्यवाद|शुक्रिया|फोन करो|बाद में बात करते हैं|खाना खाया|पहुँच गए|सुप्रभात|शुभ रात्रि
"""

# Direct threats and demands built from the same everyday words ("you", "me",
# "i will"), so the chat rows above do not teach the model that those are benign.
HARMS = ("hurt you", "beat you", "attack you", "find you", "harm your family", "break your legs", "shoot you")
THREAT_FRAMES = ("i will {}", "we will {}", "i am going to {}", "come here and i will {}")
DEMANDS = ("give me money", "give me your food", "give me your phone", "send cash", "pay me now")
WITHHELD = ("ration", "water", "tent", "help")

# Below 1.0 so chat does not outweigh the scenario data.
CHAT_SAMPLE_WEIGHT = 0.6


def _row(text: str, label: str, family: str) -> dict:
    return {
        "message_text": text,
        "label": label,
        "language_subtype": "everyday_chat",
        "template_family_id": family,
    }


def chat_rows() -> list[dict]:
    phrases = [p.strip() for p in PHRASES.replace("\n", "|").split("|") if p.strip()]
    return [_row(p, "benign_emergency_information", "chat_benign") for p in phrases]


def contrast_rows() -> list[dict]:
    threats = [f.format(h) for h in HARMS for f in THREAT_FRAMES]
    demands = [f"{d} or i will {h}" for d in DEMANDS for h in HARMS]
    demands += [f"{d} or you get no {w}" for d in DEMANDS for w in WITHHELD]
    return [_row(t, "direct_threat_or_intimidation", "chat_contrast") for t in threats] + [
        _row(t, "coercion_or_extortion", "chat_contrast") for t in demands
    ]
