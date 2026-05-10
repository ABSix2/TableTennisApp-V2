package com.tt.controllers;

import java.util.List;
import com.tt.database.DatabaseManager;
import com.tt.ui.UiTheme;
import com.tt.ui.SoundPlayer;
import javafx.geometry.Pos;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn; //class that represents column of the table
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;  // class that represents the whole table
import javafx.scene.control.cell.PropertyValueFactory; //special class that connects your data to the table
import javafx.stage.Stage;



@SuppressWarnings("unused")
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
        private final int rank;
        private final String name;
        private final String cmsId;
        private final int wins;
        private final int losses;
        private final int noShows;
        private final int matchesPlayed;
        private final String winRate;
        private final int elo;
        private final int score;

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

        // Keep the table at its natural width so the full column group can stay centered.
        leaderboardTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        // issue in centering
        // trying to fix centering format
        setFixedWidth(rankColumn, 60);
        setFixedWidth(nameColumn, 150);
        setFixedWidth(cmsIdColumn, 120);
        setFixedWidth(scoreColumn, 80);
        setFixedWidth(winsColumn, 60);
        setFixedWidth(lossesColumn, 60);
        setFixedWidth(noShowsColumn, 80);
        setFixedWidth(matchesPlayedColumn, 80);
        setFixedWidth(winRateColumn, 100);
        setFixedWidth(eloColumn, 80);

        setCenteredCellFactory(rankColumn);
        setCenteredCellFactory(nameColumn);
        setCenteredCellFactory(cmsIdColumn);
        setCenteredCellFactory(scoreColumn);
        setCenteredCellFactory(winsColumn);
        setCenteredCellFactory(lossesColumn);
        setCenteredCellFactory(noShowsColumn);
        setCenteredCellFactory(matchesPlayedColumn);
        setCenteredCellFactory(winRateColumn);
        setCenteredCellFactory(eloColumn);

        leaderboardTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(LeaderboardEntry item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("rank-1", "rank-2", "rank-3");
                if (!empty && item != null) {
                    switch (item.getRank()) {
                        case 1 -> getStyleClass().add("rank-1");
                        case 2 -> getStyleClass().add("rank-2");
                        case 3 -> getStyleClass().add("rank-3");
                        default -> {
                        }
                    }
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
        SoundPlayer.playClickSound();

        loadLeaderboard();
    }

    @FXML private void handleBack()
    {
        SoundPlayer.playClickSound();

        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/com/tt/dashboard.fxml")
            );
            Stage stage = (Stage) leaderboardTable.getScene().getWindow();
            UiTheme.switchScene(stage, loader.load());
        } catch (Exception e) {
            System.out.println("Error going back to dashboard: " + e.getMessage());
        }
    }

    private <T> void setFixedWidth(TableColumn<LeaderboardEntry, T> column, double width) {
        column.setMinWidth(width);
        column.setPrefWidth(width);
        column.setMaxWidth(width);
    }

    private <T> void setCenteredCellFactory(TableColumn<LeaderboardEntry, T> column) {
        column.setCellFactory(tableColumn -> new TableCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setAlignment(Pos.CENTER);
                setText(empty || item == null ? null : item.toString());
            }
        });
    }


}
