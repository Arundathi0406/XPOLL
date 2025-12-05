package com.crio.xpoll.model;

import java.util.List;

public class Poll {
    private int pollId;
    private int userId;
    private String question;
    private List<Choice> choices;
    private boolean isClosed;

    // Constructor with all fields - this is the one your DAO expects
    public Poll(int pollId, int userId, String question, List<Choice> choices, boolean isClosed) {
        this.pollId = pollId;
        this.userId = userId;
        this.question = question;
        this.choices = choices;
        this.isClosed = isClosed;
    }

    // Added to resolve getId() usage in test cases
    public int getId() {
        return pollId;
    }

    public int getPollId() {
        return pollId;
    }

    public int getUserId() {
        return userId;
    }

    public String getQuestion() {
        return question;
    }

    public List<Choice> getChoices() {
        return choices;
    }

    public boolean isClosed() {
        return isClosed;
    }
}
