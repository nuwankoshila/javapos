module com.smartpos {

    // JavaFX
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.graphics;
    requires javafx.base;
    requires javafx.swing;

    // JDK
    requires java.sql;
    requires java.net.http;
    requires java.desktop;
    requires java.naming;

    // Database
    requires com.zaxxer.hikari;
    requires org.xerial.sqlitejdbc;
    requires org.postgresql.jdbc;

    // JSON
    requires com.fasterxml.jackson.databind;
    requires com.fasterxml.jackson.datatype.jsr310;

    // Google APIs
    requires com.google.api.services.sheets;
    requires com.google.auth.oauth2;
    requires com.google.auth;
    requires com.google.api.client;
    requires com.google.api.client.json.jackson2;
    requires google.api.client;
    requires com.google.api.client.json.gson;

    // Security
    // NOTE: at.favre.lib:bcrypt has NO Automatic-Module-Name in any version
    // so it cannot be listed in a requires clause. It is kept on the classpath
    // (unnamed module) and is automatically readable by all named modules.
    // The BCrypt calls in your code continue to work without this line.
    requires org.bouncycastle.provider;

    // Barcode
    requires com.google.zxing;
    requires com.google.zxing.javase;

    // iText 7 PDF — filename-based automodules
    requires kernel;
    requires layout;
    requires io;

    // Serial port
    requires com.fazecast.jSerialComm;

    // Utilities
    requires org.slf4j;
    requires org.apache.commons.lang3;

    // Opens for JavaFX FXML injection
    opens com.smartpos.app              to javafx.fxml;
    opens com.smartpos.dashboard        to javafx.fxml;
    opens com.smartpos.pos              to javafx.fxml;
    opens com.smartpos.products         to javafx.fxml;
    opens com.smartpos.inventory        to javafx.fxml;
    opens com.smartpos.purchases        to javafx.fxml;
    opens com.smartpos.suppliers        to javafx.fxml;
    opens com.smartpos.customers        to javafx.fxml;
    opens com.smartpos.sales            to javafx.fxml;
    opens com.smartpos.expenses         to javafx.fxml;
    opens com.smartpos.cash             to javafx.fxml;
    opens com.smartpos.reports          to javafx.fxml;
    opens com.smartpos.users            to javafx.fxml;
    opens com.smartpos.synchronization  to javafx.fxml;
    opens com.smartpos.security         to javafx.fxml;
    opens com.smartpos.hardware         to javafx.fxml;
    opens com.smartpos.utilities        to javafx.fxml, javafx.graphics;
    opens com.smartpos.models           to javafx.base, com.fasterxml.jackson.databind;

    // Exports
    exports com.smartpos.app;
    exports com.smartpos.models;
    exports com.smartpos.utilities;
    exports com.smartpos.security;
    exports com.smartpos.hardware;
    exports com.smartpos.pos;
}