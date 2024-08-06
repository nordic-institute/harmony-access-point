package eu.domibus.configuration.api;

import java.io.InputStream;

public class DomibusResource {

    protected String name;
    protected String description;
    protected String location;
    protected InputStream inputStream;

    public DomibusResource(String name, String description, String location, InputStream inputStream) {
        this.name = name;
        this.description = description;
        this.location = location;
        this.inputStream = inputStream;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public InputStream getInputStream() {
        return inputStream;
    }

    public void setInputStream(InputStream inputStream) {
        this.inputStream = inputStream;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
