package example.com;

import java.sql.Date;
import java.sql.Timestamp;

public class Appointment {
    private final int id;
    private final String service;
    private final Date date;
    private final String time;
    private final String status;
    private final String clientName;
    private final String clientPhone;
    private final Timestamp createdAt;

    public Appointment(
            int id,
            String service,
            Date date,
            String time,
            String status,
            String clientName,
            String clientPhone,
            Timestamp createdAt
    ) {
        this.id = id;
        this.service = service;
        this.date = date;
        this.time = time;
        this.status = status;
        this.clientName = clientName;
        this.clientPhone = clientPhone;
        this.createdAt = createdAt;
    }

    public int getId() {
        return id;
    }

    public String getService() {
        return service;
    }

    public Date getDate() {
        return date;
    }

    public String getTime() {
        return time;
    }

    public String getStatus() {
        return status;
    }

    public String getClientName() {
        return clientName;
    }

    public String getClientPhone() {
        return clientPhone;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }
}
