package com.tt.controllers;

import java.util.List;
import com.tt.database.DatabaseManager;
import com.tt.ui.UiTheme;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn; //class that represents column of the table
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;  // class that represents the whole table
import javafx.scene.control.cell.PropertyValueFactory; //special class that connects your data to the table
import javafx.stage.Stage;



public class LeaderboardController {
    @FXML private TableView<LeaderboardEntry> leaderboardTable;

    @FXML private TableColumn<LeaderboardEntry, Integer> rankColumn;
    @FXML private TableColumn<LeaderboardEntry, String> nameColumn;
    @FXML private TableColumn<LeaderboardEntry, String> cmsIdColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> winsColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> lossesColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> noShowsColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> matchesPlayedColumn;
    @FXML private TableColumn<LeaderboardEntry, String> winRateColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> eloColumn;
    @FXML private TableColumn<LeaderboardEntry, Integer> scoreColumn;


    public static class LeaderboardEntry
    {
        private int rank;
        private String name;
        private String cmsId;
        private int wins;
        private int losses;
        private int noShows;
        private int matchesPlayed;
        private String winRate;
        private int elo;
        private int score;

        public LeaderboardEntry(int rank, String name, String cmsId, int wins, int losses, int noShows, int matchesPlayed, String winRate, int elo, int score)
        {
            this.rank = rank;
            this.name = name;
            this.cmsId = cmsId;
            this.wins = wins;
            this.losses = losses;
            this.noShows = noShows;
            this.matchesPlayed = matchesPlayed;
            this.winRate = winRate;
            this.elo = elo;
            this.score = score;
        }

        public int getRank() { return rank; }
        public String getName() { return name; }
        public String getCmsId() { return cmsId; }
        public int getWins() { return wins; }
        public int getLosses() { return losses; }
        public int getNoShows() { return noShows; }
        public int getMatchesPlayed() { return matchesPlayed; }
        public String getWinRate() { return winRate; }
        public int getElo() { return elo; }
        public int getScore() { return score; }
    }

    public void initialize()
    {
        rankColumn.setCellValueFactory(new PropertyValueFactory<>("rank")); //"rank" -> calls getRank(), "cmsId" -> calls getCmsId(
        nameColumn.setCellValueFactory(new PropertyValueFactory<>("name"));
        cmsIdColumn.setCellValueFactory(new PropertyValueFactory<>("cmsId"));
        winsColumn.setCellValueFactory(new PropertyValueFactory<>("wins"));
        lossesColumn.setCellValueFactory(new PropertyValueFactory<>("losses"));
        noShowsColumn.setCellValueFactory(new PropertyValueFactory<>("noShows"));
        matchesPlayedColumn.setCellValueFactory(new PropertyValueFactory<>("matchesPlayed"));
        winRateColumn.setCellValueFactory(new PropertyValueFactory<>("winRate"));
        eloColumn.setCellValueFactory(new PropertyValueFactory<>("elo"));
        scoreColumn.setCellValueFactory(new PropertyValueFactory<>("score"));

        leaderboardTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(LeaderboardEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                getStyleClass().removeAll("rank-1", "rank-2", "rank-3");
                if (empty || entry == null) {
                    return;
                }

                if (entry.getRank() == 1) {
                    getStyleClass().add("rank-1");
                } else if (entry.getRank() == 2) {
                    getStyleClass().add("rank-2");
                } else if (entry.getRank() == 3) {
                    getStyleClass().add("rank-3");
                }
            }
        });

        loadLeaderboard();
    }

    private void loadLeaderboard()
    {
        leaderboardTable.getItems().clear();    // remove the current rows of the table

        List<DatabaseManager.PlayerStats> stats = DatabaseManager.getLeaderboard(); //PlayerStats class is created to hold stat of a player
                                                            // Get leaderboard fetches raw stats of each player (list of rows, each row for a player)
        int rank = 1;

        for (DatabaseManager.PlayerStats stat : stats)
        {
            int matchesPlayed = stat.wins + stat.losses;
            String winRate = matchesPlayed > 0 ? String.format("%.2f%%", (double) stat.wins / matchesPlayed * 100) : "0%";

            leaderboardTable.getItems().add(new LeaderboardEntry(
                    rank++,
                    stat.name,
                    stat.cmsId,
                    stat.wins,
                    stat.losses,
                    stat.noShows,
                    matchesPlayed,
                    winRate,
                    stat.eloRating,
                    stat.rankingScore
            ));
        }
    }

    @FXML private void handleRefresh()
    {
        loadLeaderboard();
    }

    @FXML private void handleBack()
    {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/dashboard.fxml")
            );
            Scene scene = new Scene(loader.load(), 500, 650);
            UiTheme.apply(scene);
            Stage stage = (Stage) leaderboardTable.getScene().getWindow();
            stage.setScene(scene);
        } catch (Exception e) {
            System.out.println("Error going back to dashboard: " + e.getMessage());
        }
    }


}

