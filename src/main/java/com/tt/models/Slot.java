package com.tt.models;

public class Slot
{
    private String slotDate;
    private int id;
    private int tableId;
    private String day;
    private String time;
    private boolean isAvailable;

    public Slot(int id, int tableId, String day, String slotDate, String time, boolean isAvailable) {
        this.id = id;
        this.tableId = tableId;
        this.day = day;
        this.time = time;
        this.isAvailable = isAvailable;
        this.slotDate = slotDate;
    }

    public int getId() {
        return id;
    }
    public int getTableId() {
        return tableId;
    }

    public int getTableNumber() {
        return tableId;
    }
    public String getDay() {
        return day;
    }
    public String getTime() {
        return time;
    }
    public boolean isAvailable() {
        return isAvailable;
    }

    public String getSlotDate() {
        return slotDate;
    }
}