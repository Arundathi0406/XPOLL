package com.crio.xpoll.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.crio.xpoll.model.Choice;
import com.crio.xpoll.model.Poll;
import com.crio.xpoll.model.PollSummary;
import com.crio.xpoll.util.DatabaseConnection;

/**
 * Data Access Object (DAO) for managing polls in the XPoll application.
 * Provides methods for creating, retrieving, closing polls, and fetching poll summaries.
 */
public class PollDAO {

    private final DatabaseConnection databaseConnection;

    /**
     * Constructs a PollDAO with the specified DatabaseConnection.
     *
     * @param databaseConnection The DatabaseConnection to be used for database operations.
     */
    public PollDAO(DatabaseConnection databaseConnection) {
        this.databaseConnection = databaseConnection;
    }

    /**
     * Creates a new poll with the specified question and choices.
     *
     * @param userId   The ID of the user creating the poll.
     * @param question The question for the poll.
     * @param choices  A list of choices for the poll.
     * @return The created Poll object with its associated choices.
     * @throws SQLException If a database error occurs during poll creation.
     */
    public Poll createPoll(int userId, String question, List<String> choices) throws SQLException {
        String insertPollSQL = "INSERT INTO polls (user_id, question, is_closed) VALUES (?, ?, false)";
        String insertChoiceSQL = "INSERT INTO choices (poll_id, choice_text) VALUES (?, ?)";

        Connection conn = null;
        PreparedStatement pollStmt = null;
        PreparedStatement choiceStmt = null;
        ResultSet generatedKeys = null;

        try {
            conn = databaseConnection.getConnection();
            conn.setAutoCommit(false); // begin transaction

            // Insert poll and get generated pollId
            pollStmt = conn.prepareStatement(insertPollSQL, Statement.RETURN_GENERATED_KEYS);
            pollStmt.setInt(1, userId);
            pollStmt.setString(2, question);
            pollStmt.executeUpdate();

            generatedKeys = pollStmt.getGeneratedKeys();
            if (!generatedKeys.next()) {
                conn.rollback();
                throw new SQLException("Creating poll failed, no ID obtained.");
            }
            int pollId = generatedKeys.getInt(1);

            // Insert choices
            choiceStmt = conn.prepareStatement(insertChoiceSQL);
            for (String choiceText : choices) {
                choiceStmt.setInt(1, pollId);
                choiceStmt.setString(2, choiceText);
                choiceStmt.addBatch();
            }
            choiceStmt.executeBatch();

            conn.commit();

            // Retrieve all choices with their generated IDs
            List<Choice> choiceList = new ArrayList<>();
            String selectChoicesSQL = "SELECT id, poll_id, choice_text FROM choices WHERE poll_id = ?";
            try (PreparedStatement choiceSelectStmt = conn.prepareStatement(selectChoicesSQL)) {
                choiceSelectStmt.setInt(1, pollId);
                try (ResultSet rs = choiceSelectStmt.executeQuery()) {
                    while (rs.next()) {
                        choiceList.add(new Choice(
                            rs.getInt("id"),
                            rs.getInt("poll_id"),
                            rs.getString("choice_text")
                        ));
                    }
                }
            }

            return new Poll(pollId, userId, question, choiceList, false);

        } catch (SQLException e) {
            if (conn != null) conn.rollback();
            throw e;
        } finally {
            if (generatedKeys != null) generatedKeys.close();
            if (pollStmt != null) pollStmt.close();
            if (choiceStmt != null) choiceStmt.close();
            if (conn != null) conn.setAutoCommit(true);
        }
    }

    /**
     * Retrieves a poll by its ID.
     *
     * @param pollId The ID of the poll to retrieve.
     * @return The Poll object with its associated choices.
     * @throws SQLException If a database error occurs or the poll is not found.
     */
    public Poll getPoll(int pollId) throws SQLException {
        String pollSQL = "SELECT user_id, question, is_closed FROM polls WHERE id = ?";
        String choicesSQL = "SELECT id, poll_id, choice_text FROM choices WHERE poll_id = ?";

        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement pollStmt = conn.prepareStatement(pollSQL);
             PreparedStatement choicesStmt = conn.prepareStatement(choicesSQL)) {

            pollStmt.setInt(1, pollId);
            try (ResultSet pollRs = pollStmt.executeQuery()) {
                if (!pollRs.next()) {
                    throw new SQLException("Poll not found for ID: " + pollId);
                }
                int userId = pollRs.getInt("user_id");
                String question = pollRs.getString("question");
                boolean isClosed = pollRs.getBoolean("is_closed");

                choicesStmt.setInt(1, pollId);
                List<Choice> choiceList = new ArrayList<>();
                try (ResultSet choicesRs = choicesStmt.executeQuery()) {
                    while (choicesRs.next()) {
                        choiceList.add(new Choice(
                            choicesRs.getInt("id"),
                            choicesRs.getInt("poll_id"),
                            choicesRs.getString("choice_text")
                        ));
                    }
                }

                return new Poll(pollId, userId, question, choiceList, isClosed);
            }
        }
    }

    /**
     * Closes a poll by updating its status in the database.
     *
     * @param pollId The ID of the poll to close.
     * @throws SQLException If a database error occurs during the update.
     */
    public void closePoll(int pollId) throws SQLException {
        String closePollSQL = "UPDATE polls SET is_closed = true WHERE id = ?";

        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(closePollSQL)) {
            stmt.setInt(1, pollId);
            int updatedRows = stmt.executeUpdate();
            if (updatedRows == 0) {
                throw new SQLException("Poll not found or could not be closed for ID: " + pollId);
            }
        }
    }

    /**
     * Retrieves a list of poll summaries for the specified poll.
     *
     * @param pollId The ID of the poll for which to retrieve summaries.
     * @return A list of PollSummary objects containing the poll question, choice text, and response count.
     * @throws SQLException If a database error occurs during the query.
     */
    public List<PollSummary> getPollSummaries(int pollId) throws SQLException {
        String summarySQL = "SELECT p.question, c.choice_text, COUNT(*) AS response_count " +
                            "FROM polls p " +
                            "JOIN choices c ON p.id = c.poll_id " +
                            "LEFT JOIN responses r ON c.id = r.choice_id " +
                            "WHERE p.id = ? " +
                            "GROUP BY c.id, c.choice_text, p.question " +
                            "ORDER BY c.id";
    
        List<PollSummary> summaries = new ArrayList<>();
    
        try (Connection conn = databaseConnection.getConnection();
             PreparedStatement stmt = conn.prepareStatement(summarySQL)) {
            stmt.setInt(1, pollId);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String question = rs.getString("question");
                    String choiceText = rs.getString("choice_text");
                    int responseCount = rs.getInt("response_count");
    
                    summaries.add(new PollSummary(question, choiceText, responseCount));
                }
            }
        }
    
        return summaries;
    }
    
}
