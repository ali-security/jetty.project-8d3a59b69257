//
//  ========================================================================
//  Copyright (c) 1995-2022 Mort Bay Consulting Pty Ltd and others.
//  ------------------------------------------------------------------------
//  All rights reserved. This program and the accompanying materials
//  are made available under the terms of the Eclipse Public License v1.0
//  and Apache License v2.0 which accompanies this distribution.
//
//      The Eclipse Public License is available at
//      http://www.eclipse.org/legal/epl-v10.html
//
//      The Apache License v2.0 is available at
//      http://www.opensource.org/licenses/apache2.0.php
//
//  You may elect to redistribute this code under either of these licenses.
//  ========================================================================
//

package org.eclipse.jetty.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.eclipse.jetty.http.HttpStatus;
import org.eclipse.jetty.http.HttpTester;
import org.eclipse.jetty.server.handler.AbstractHandler;
import org.eclipse.jetty.util.IO;
import org.eclipse.jetty.util.component.LifeCycle;
import org.eclipse.jetty.util.log.StacklessLogging;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

public class ChunkSizeExtensionTest
{
    private final Queue<String> _uris = new ConcurrentLinkedQueue<>();
    private Server _server;
    private LocalConnector _connector;

    public void start() throws Exception
    {
        _server = new Server();
        _connector = new LocalConnector(_server);
        _server.addConnector(_connector);
        _server.setHandler(new AbstractHandler()
        {
            @Override
            public void handle(String target, Request baseRequest, HttpServletRequest request, HttpServletResponse response) throws IOException
            {
                baseRequest.setHandled(true);
                _uris.add(request.getRequestURI());
                String content = IO.toString(request.getInputStream(), StandardCharsets.ISO_8859_1);
                response.setContentType("text/plain");
                response.getWriter().print("RECEIVED=" + content);
            }
        });
        _server.start();
    }

    @AfterEach
    public void dispose() throws Exception
    {
        LifeCycle.stop(_server);
    }

    private void assertAccepted(String request, String content) throws Exception
    {
        HttpTester.Response response = HttpTester.parseResponse(_connector.getResponse(request, 5, TimeUnit.SECONDS));
        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("RECEIVED=" + content));
    }

    private void assertRejected(String request) throws Exception
    {
        try (StacklessLogging ignored = new StacklessLogging(HttpChannel.class))
        {
            String response = _connector.getResponse(request, 5, TimeUnit.SECONDS);
            assertThat(response, not(containsString(" 200 ")));
            assertThat(response, not(containsString("RECEIVED=")));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionNoValue(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "10$W;$Wext\r\n" +
            "0123456789ABCDEF\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "0123456789ABCDEF");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionWithValue(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1$W;$Wext$W=$Wval\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "X");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionWithQuotedValue(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1$W;$Wext$W=$W\"val\"\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "X");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsNoValues(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W;$Wext2\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "0123");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsWithValues(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W=$W1$W;$Wext2$W=$W2\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "0123");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsWithQuotes(boolean bws) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W=$W\"1\"$W;$Wext2$W=$W\"2\"\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request.replace("$W", bws ? "\t" : ""), "0123");
    }

    @Test
    public void testEmptyExtension() throws Exception
    {
        start();

        // Cannot legally have an empty extension block after the ';' character.
        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a;\r\n" +
            "0123456789\r\n" +
            "0\r\n" +
            "\r\n";
        assertRejected(request);
    }

    @Test
    public void testQuotesWithinQuotes() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1;a=\"\\\"val\\\"\"\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n";
        assertAccepted(request, "X");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testTerminalChunkWithExtension(boolean quoted) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext=$Q1$Q\r\n" +
            "\r\n";
        assertAccepted(request.replace("$Q", quoted ? "\"" : ""), "0123456789");
    }

    @Test
    public void testTerminalChunkWithExtensionNoValue() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext\r\n" +
            "\r\n";
        assertAccepted(request, "0123456789");
    }

    @Test
    public void testTerminalChunkWithExtensionWithTrailers() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext\r\n" +
            "Trailer: value\r\n" +
            "\r\n";
        assertAccepted(request, "0123456789");
    }

    @ParameterizedTest
    @ValueSource(strings = {";=val", ";ext=", ";ext=\"val", ";ext@", " ", "x", ";ext ", ";ext=\"val\" "})
    public void testInvalidExtension(String extension) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a" + extension + "\r\n" +
            "0123456789\r\n" +
            "0\r\n" +
            "\r\n";
        assertRejected(request);
    }

    @Test
    public void testExtensionTooLarge() throws Exception
    {
        start();

        // Chunk extensions are counted towards the request header size limit.
        char[] name = new char[2 * new HttpConfiguration().getRequestHeaderSize()];
        Arrays.fill(name, 'x');
        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a;" + new String(name) + "\r\n" +
            "0123456789\r\n" +
            "0\r\n" +
            "\r\n";
        assertRejected(request);
    }

    @Test
    public void testLineFeedInQuotedExtensionDoesNotSmuggleRequest() throws Exception
    {
        start();

        // A front-end honouring the quoted-string sees one request whose chunk extension
        // spans up to the closing quote; a lenient parser ends the chunk-size line at the
        // bare LF inside the quotes and then sees a second, smuggled, request.
        String request = "POST /one HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1;ext=\"\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n" +
            "GET /smuggled HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "\r\n" +
            "\"\r\n" +
            "Y\r\n" +
            "0\r\n" +
            "\r\n";

        try (StacklessLogging ignored = new StacklessLogging(HttpChannel.class))
        {
            LocalConnector.LocalEndPoint endPoint = _connector.executeRequest(request);
            endPoint.waitUntilClosedOrIdleFor(1, TimeUnit.SECONDS);
            String responses = endPoint.takeOutputString();

            assertThat(_uris, hasItem("/one"));
            assertThat(_uris, not(hasItem("/smuggled")));
            assertThat(responses, not(containsString("RECEIVED=")));
        }
    }

    @Test
    public void testChunkDataNotTerminatedByLineEndDoesNotSmuggleRequest() throws Exception
    {
        start();

        // The bytes following the chunk data must be a line terminator, they
        // must not be parsed as the next chunk size and then as a next request.
        String request = "POST /one HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "3\r\n" +
            "abc0\r\n" +
            "\r\n" +
            "GET /smuggled HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "\r\n";

        try (StacklessLogging ignored = new StacklessLogging(HttpChannel.class))
        {
            LocalConnector.LocalEndPoint endPoint = _connector.executeRequest(request);
            endPoint.waitUntilClosedOrIdleFor(1, TimeUnit.SECONDS);
            String responses = endPoint.takeOutputString();

            assertThat(_uris, hasItem("/one"));
            assertThat(_uris, not(hasItem("/smuggled")));
            assertThat(responses, not(containsString("RECEIVED=")));
        }
    }
}
