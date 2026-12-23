package com.datingapp.backend.seed;

import java.util.Random;

/** Invented chat lines and complaint reasons for the synthetic seed (a few with emoji, as people write). */
final class SeedTexts {

    private static final String[] OPENING = {"Hi! I liked your profile \uD83D\uDE42", "Hey, how is your week going?", "Hello! Fellow coffee person?",
        "Hi there, nice to match with you", "Hey! Your weekend plans sound great", "Merhaba! How are you?"};
    private static final String[] LINES = {"Pretty good, thanks! Busy week at work.", "Have you been to the new place by the water?",
        "I could go for a long walk this weekend.", "What kind of music are you into lately?", "Haha, that's a good one \uD83D\uDE02",
        "I'm more of a tea person, honestly.", "Do you cook? I'm trying a new recipe tonight.", "That sounds lovely.",
        "I've never tried that, is it worth it?", "Sunday works for me.", "Same here!", "Tell me more about the trip \u2708\uFE0F",
        "I just finished a great book.", "Do you prefer mountains or the sea?", "Definitely the sea \uD83C\uDF0A",
        "Want to grab a coffee sometime?", "Sure, let's pick a day.", "That made my day \u2764\uFE0F", "Good luck with the run tomorrow!",
        "Thanks! I'll let you know how it goes."};
    private static final String[] REASONS = {"Asked for money in the first message.", "Rude and insulting messages.",
        "The photos look like they belong to someone else.", "Keeps messaging after I asked them to stop.",
        "Profile text contains a phone number and advertising.", "Inappropriate comments about my appearance.",
        "Pretended to be someone else.", "Spam links in the chat."};

    private SeedTexts(){
    }

    static String message(Random random, int position){
        return position == 0 ? OPENING[random.nextInt(OPENING.length)] : LINES[random.nextInt(LINES.length)];
    }

    static String complaint(Random random){
        return REASONS[random.nextInt(REASONS.length)];
    }
}
