package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The ambient screen's weather (Weather): Open-Meteo's forecast and geocoding answers read from small fixtures (an
 * invented evening of light rain), the rain's next change, the words for WMO's codes, and an answer that isn't one.
 */
public class WeatherTest {
    private static String fixture(String name) throws IOException {
        try (InputStream in = WeatherTest.class.getResourceAsStream("/weather/" + name)) {
            assertNotNull(name, in);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Test(timeout = 20000) public void aForecastIsRead() throws IOException {
        Weather.Now w = Weather.parse(fixture("forecast.json"));
        assertNotNull(w);
        assertEquals(9, w.temp);
        assertEquals(61, w.code);
        assertEquals(11, w.high);
        assertEquals(6, w.low);
        assertEquals("Light rain", w.words());
        // Raining at 20:30, the first dry hour is 23:00.
        assertEquals("dry by 23:00", w.change);
        assertEquals("High 11° · Low 6° · dry by 23:00", w.line());
        assertEquals(Weather.RAIN, Weather.kind(w.code));
    }

    @Test(timeout = 20000) public void dryNowSaysWhenTheRainComes() {
        String json = "{\"current\":{\"time\":\"2026-12-12T15:10\",\"temperature_2m\":4.4,\"weather_code\":2},"
                + "\"hourly\":{\"time\":[\"2026-12-12T15:00\",\"2026-12-12T16:00\",\"2026-12-12T17:00\"],"
                + "\"precipitation\":[0,0,0.8],\"weather_code\":[2,3,71]},"
                + "\"daily\":{\"temperature_2m_max\":[5.0],\"temperature_2m_min\":[-1.4]}}";
        Weather.Now w = Weather.parse(json);
        assertNotNull(w);
        assertEquals("snow from 17:00", w.change);
        assertEquals(-1, w.low);
        assertEquals("Partly cloudy", w.words());
        assertEquals("High 5° · Low -1° · snow from 17:00", w.line());
    }

    @Test(timeout = 20000) public void notAForecastIsNone() {
        assertNull(Weather.parse("{\"error\":true,\"reason\":\"Latitude must be in range\"}"));
        assertNull(Weather.parse("<html>"));
        assertNull(Weather.parse(""));
    }

    @Test(timeout = 20000) public void placesAreRead() throws IOException {
        List<Weather.Place> p = Weather.parsePlaces(fixture("places.json"));
        assertEquals(2, p.size());
        assertEquals("Millbrook, England, United Kingdom", p.get(0).line());
        assertEquals(50.91, p.get(0).lat, 1e-9);
        assertEquals(-73.69, p.get(1).lon, 1e-9);
        assertTrue(Weather.parsePlaces("{\"generationtime_ms\":0.1}").isEmpty());
        assertTrue(Weather.parsePlaces("nonsense").isEmpty());
    }

    @Test(timeout = 20000) public void addressesNameOnlyThePlace() {
        String f = Weather.forecastUrl(50.91, -1.43);
        assertTrue(f, f.startsWith("https://api.open-meteo.com/v1/forecast?latitude=50.9100&longitude=-1.4300&"));
        assertEquals("https://geocoding-api.open-meteo.com/v1/search?name=St+Ives&count=8&language=en&format=json",
                Weather.placesUrl("St Ives "));
    }

    @Test(timeout = 20000) public void codesHaveWordsAndKinds() {
        assertEquals("Clear", Weather.words(0));
        assertEquals(Weather.CLEAR, Weather.kind(0));
        assertEquals(Weather.FOG, Weather.kind(45));
        assertEquals(Weather.SNOW, Weather.kind(73));
        assertEquals(Weather.STORM, Weather.kind(95));
        assertEquals(Weather.CLOUD, Weather.kind(3));
    }
}
