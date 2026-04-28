package com.tt;

import com.tt.models.Player;

public class Session        // This call temporarily hold the player who has signed in
                            // this allows for its information to be accessed anywhere we want
{
    private static Player loggedInPlayer = null;

    public static void setPlayer(Player player)
    {
        loggedInPlayer = player;
    }

    public static Player getPlayer()
    {
        return loggedInPlayer;
    }

    public static void logout()
    {
        loggedInPlayer = null;
    }

    public static boolean isLoggedIn()
    {
        return loggedInPlayer != null;
    }



}
