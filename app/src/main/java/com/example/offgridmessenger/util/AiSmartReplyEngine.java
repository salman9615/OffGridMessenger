package com.example.offgridmessenger.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * On-Device AI Intent Classifier and Smart Reply Generator (Assignment 4 Task 6).
 * Analyzes incoming message context and generates smart contextual response chips.
 */
public final class AiSmartReplyEngine {
    private AiSmartReplyEngine() {}

    public static List<String> generateSmartReplies(String incomingMsgText) {
        return generateSmartReplies(incomingMsgText, null);
    }

    public static List<String> generateSmartReplies(String incomingMsgText, String peerName) {
        List<String> replies = new ArrayList<>();
        String nameStr = (peerName != null && !peerName.trim().isEmpty()) ? " " + peerName.trim().split("\\s+")[0] : "";

        if (incomingMsgText == null || incomingMsgText.trim().isEmpty()) {
            replies.add("Hey" + nameStr + "! 👋");
            replies.add("How are you?");
            replies.add("I'm online 🟢");
            return replies;
        }

        String lower = incomingMsgText.toLowerCase(Locale.ROOT).trim();

        if (lower.contains("hello") || lower.contains("hi") || lower.contains("hey") || lower.contains("aoa") || lower.contains("salam") || lower.contains("kaise")) {
            replies.add("Walaikum Assalam" + nameStr + "! 👋");
            replies.add("Main bilkul theek hoon! 😊");
            replies.add("Hey" + nameStr + "! How are you doing?");
            replies.add("Kya haal hai" + nameStr + "? ✨");
            replies.add("All good here, aap sunaein? 🟢");
        } else if (lower.contains("where") || lower.contains("location") || lower.contains("nearby") || lower.contains("kaha") || lower.contains("kidhar")) {
            replies.add("Main raste me hoon" + nameStr + "! 🚗");
            replies.add("I'm nearby in range 📍");
            replies.add("On my way, bas 5 mins! ⚡");
            replies.add("OffGrid Mesh se connected 📡");
            replies.add("Aas paas hi hoon! 😊");
        } else if (lower.contains("meeting") || lower.contains("meet") || lower.contains("time") || lower.contains("kab") || lower.contains("chalein")) {
            replies.add("Bas 10 minute me milte hain! ⏰");
            replies.add("Haan bilkul, done karo" + nameStr + " 👍");
            replies.add("Sounds good, let's meet! 😊");
            replies.add("Zaroor, sham ko milte hain ✨");
            replies.add("Sure, I'll be there! 👌");
        } else if (lower.contains("thanks") || lower.contains("thank") || lower.contains("shukriya") || lower.contains("meharbani")) {
            replies.add("Koi baat nahi" + nameStr + "! 😊");
            replies.add("You're welcome! 👍");
            replies.add("Bohot shukriya! 🙏");
            replies.add("Anytime, happy to help! 🤝");
            replies.add("Bilkul, jab chahein! 👌");
        } else if (lower.contains("photo") || lower.contains("pic") || lower.contains("image") || lower.contains("📷")) {
            replies.add("Zabardast photo" + nameStr + "! 📷");
            replies.add("Awesome picture! 🔥");
            replies.add("Bohot achi hai! 👌");
            replies.add("Love this click! ❤️");
            replies.add("Looks great, thanks for sharing! ✨");
        } else if (lower.contains("audio") || lower.contains("voice") || lower.contains("🎙️")) {
            replies.add("Suni voice note, samjh aa gayi! 🎙️");
            replies.add("Got your voice note! 🎧");
            replies.add("Sunte hain abhi" + nameStr + "... 🎧");
            replies.add("Sahi hai, clear audio! 👍");
            replies.add("Understood, thanks! 👌");
        } else if (lower.contains("?")) {
            replies.add("Haan bilkul! 👍");
            replies.add("Yes, absolutely! ✨");
            replies.add("Main dekh kar batata hoon" + nameStr + " 🔍");
            replies.add("Let me check and confirm! 🧐");
            replies.add("Nahi, abhi nahi.");
        } else {
            replies.add("Theek hai" + nameStr + "! 👍");
            replies.add("Sounds good! 👌");
            replies.add("Samjh gaya, shukriya! 😊");
            replies.add("Got it, talk soon! ✨");
            replies.add("Baad me baat karte hain! 👋");
        }

        return replies;
    }
}
