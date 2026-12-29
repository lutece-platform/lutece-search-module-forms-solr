/*
 * Copyright (c) 2002-2021, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.forms.modules.solr.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeDate;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeNumbering;
import fr.paris.lutece.plugins.genericattributes.business.Response;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.IEntryTypeService;
import fr.paris.lutece.plugins.search.solr.indexer.SolrItem;

/**
 * An answer that is not a number is left out of the document: it stops nothing and is never written in the log
 */
public class SolrFormsIndexerNumberTest
{
    private static final String CANARY = "canary-answer";

    private final List<LogEvent> _listEvents = new CopyOnWriteArrayList<>( );
    private Logger _logger;
    private AbstractAppender _appender;
    private Level _previousLevel;

    @BeforeEach
    void startCapture( )
    {
        _logger = (Logger) LogManager.getLogger( SolrFormsIndexer.class );
        _appender = new AbstractAppender( "SolrFormsIndexerNumberTest", null, null, true, Property.EMPTY_ARRAY )
        {
            @Override
            public void append( LogEvent event )
            {
                _listEvents.add( event.toImmutable( ) );
            }
        };
        _previousLevel = _logger.getLevel( );
        _appender.start( );
        _logger.addAppender( _appender );
        _logger.setLevel( Level.DEBUG );
    }

    @AfterEach
    void stopCapture( )
    {
        _logger.removeAppender( _appender );
        _logger.setLevel( _previousLevel );
        _appender.stop( );
    }

    @Test
    void testANumberIsIndexed( )
    {
        assertTrue( fields( "number", new EntryTypeNumbering( ), "42" ).containsValue( 42L ) );
        assertTrue( fields( "date", new EntryTypeDate( ), "1798502400000" ).containsValue( 1798502400000L ) );
        assertEquals( 0, _listEvents.size( ) );
    }

    @Test
    void testAnotherAnswerIsLeftOutAndNotWritten( )
    {
        assertTrue( fields( "numberKo", new EntryTypeNumbering( ), CANARY ).isEmpty( ) );
        assertTrue( fields( "dateKo", new EntryTypeDate( ), CANARY ).isEmpty( ) );
        fields( "dateKo", new EntryTypeDate( ), CANARY );

        assertEquals( 2, _listEvents.stream( ).filter( event -> Level.WARN.equals( event.getLevel( ) ) ).count( ), "one line by question" );
        for ( LogEvent event : _listEvents )
        {
            assertFalse( event.getMessage( ).getFormattedMessage( ).contains( CANARY ) );
            assertFalse( event.getThrown( ) != null && ExceptionUtils.getStackTrace( event.getThrown( ) ).contains( CANARY ) );
        }
    }

    @Test
    void testAnEmptyAnswerIsNotAnError( )
    {
        assertTrue( fields( "empty", new EntryTypeNumbering( ), null ).isEmpty( ) );
        assertTrue( fields( "empty", new EntryTypeDate( ), "" ).isEmpty( ) );
        assertEquals( 0, _listEvents.size( ) );
    }

    private static Map<String, Object> fields( String strQuestion, IEntryTypeService entryTypeService, String strValue )
    {
        SolrItem item = new SolrItem( );
        Response response = new Response( );
        response.setResponseValue( strValue );
        SolrFormsIndexer.addResponseValueByType( item, strQuestion.hashCode( ), strQuestion, entryTypeService, response, new StringBuilder( strQuestion ), 1 );
        return item.getDynamicFields( );
    }
}
