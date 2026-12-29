/*
 * Copyright (c) 2002-2022, City of Paris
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
package fr.paris.lutece.plugins.forms.modules.solr.service.listener;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import fr.paris.lutece.plugins.forms.business.FormResponse;
import fr.paris.lutece.plugins.forms.modules.solr.service.Utilities;
import fr.paris.lutece.plugins.forms.service.event.FormResponseEvent;
import fr.paris.lutece.plugins.search.solr.business.indexeraction.SolrIndexerAction;
import fr.paris.lutece.plugins.search.solr.business.indexeraction.SolrIndexerActionHome;
import fr.paris.lutece.plugins.search.solr.service.SolrPlugin;
import fr.paris.lutece.portal.business.indexeraction.IndexerAction;
import fr.paris.lutece.portal.service.plugin.Plugin;
import fr.paris.lutece.portal.service.plugin.PluginService;
import fr.paris.lutece.portal.service.search.IndexationService;
import fr.paris.lutece.test.LuteceTestCase;

/**
 * A form response created, changed or deleted without a workflow action is queued for the incremental indexing of Solr
 */
public class FormResponseSolrEventListenerTest extends LuteceTestCase
{
    private static final int RESPONSE = 987654;

    private final FormResponseSolrEventListener _listener = new FormResponseSolrEventListener( );

    private static Plugin solr( )
    {
        return PluginService.getPlugin( SolrPlugin.PLUGIN_NAME );
    }

    private static List<SolrIndexerAction> queued( )
    {
        return SolrIndexerActionHome.getList( solr( ) ).stream( ).filter( action -> String.valueOf( RESPONSE ).equals( action.getIdDocument( ) ) ).toList( );
    }

    @AfterEach
    protected void clearQueue( )
    {
        System.clearProperty( Utilities.PROPERTY_INDEXER_ENABLE );
        queued( ).forEach( action -> SolrIndexerActionHome.remove( action.getIdAction( ), solr( ) ) );
    }

    private static void assertQueued( int nIdTask )
    {
        List<SolrIndexerAction> listActions = queued( );
        assertEquals( 1, listActions.size( ) );
        assertEquals( nIdTask, listActions.get( 0 ).getIdTask( ) );
        assertEquals( FormResponse.RESOURCE_TYPE, listActions.get( 0 ).getTypeResource( ) );
        assertEquals( IndexationService.ALL_DOCUMENT, listActions.get( 0 ).getIdPortlet( ) );
    }

    @Test
    public void testCreationIsQueued( )
    {
        _listener.addedFormResponse( new FormResponseEvent( RESPONSE ) );
        assertQueued( IndexerAction.TASK_CREATE );
    }

    @Test
    public void testChangeIsQueued( )
    {
        _listener.updatedFormResponse( new FormResponseEvent( RESPONSE ) );
        assertQueued( IndexerAction.TASK_MODIFY );
    }

    @Test
    public void testDeletionIsQueued( )
    {
        _listener.deletedFormResponse( new FormResponseEvent( RESPONSE ) );
        assertQueued( IndexerAction.TASK_DELETE );
    }

    /** Nothing would empty the queue */
    @Test
    public void testNothingIsQueuedForADisabledIndexer( )
    {
        System.setProperty( Utilities.PROPERTY_INDEXER_ENABLE, "false" );
        _listener.updatedFormResponse( new FormResponseEvent( RESPONSE ) );
        assertTrue( queued( ).isEmpty( ) );
    }
}
