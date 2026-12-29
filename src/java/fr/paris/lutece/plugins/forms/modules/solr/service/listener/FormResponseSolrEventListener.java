/*
 * Copyright (c) 2002-2026, City of Paris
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

import org.apache.logging.log4j.LogManager;

import fr.paris.lutece.plugins.forms.business.FormResponse;
import fr.paris.lutece.plugins.forms.modules.solr.service.SolrFormsIndexer;
import fr.paris.lutece.plugins.forms.service.event.FormResponseEvent;
import fr.paris.lutece.plugins.search.solr.business.indexeraction.SolrIndexerAction;
import fr.paris.lutece.plugins.search.solr.business.indexeraction.SolrIndexerActionHome;
import fr.paris.lutece.plugins.search.solr.service.SolrPlugin;
import fr.paris.lutece.portal.business.indexeraction.IndexerAction;
import fr.paris.lutece.portal.service.event.EventAction;
import fr.paris.lutece.portal.service.event.Type;
import fr.paris.lutece.portal.service.plugin.PluginService;
import fr.paris.lutece.portal.service.search.IndexationService;
import fr.paris.lutece.portal.service.util.RepeatedErrorLog;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.ObservesAsync;

/**
 * Queues the form responses that are created, changed or deleted without a workflow action, so that the incremental indexing of Solr writes or removes their
 * document. The changes made by a workflow action are queued by plugin-solr, from the resource event of the core. plugin-forms fires its events once the
 * transaction is committed.
 */
@ApplicationScoped
public class FormResponseSolrEventListener
{
    private static final RepeatedErrorLog REPEATED_ERRORS = new RepeatedErrorLog( LogManager.getLogger( ) );
    private static final String KEY_QUEUE = "forms-solr.queue";

    /**
     * Handle the creation of a form response
     *
     * @param event
     *            the event of the form response
     */
    public void addedFormResponse( @ObservesAsync @Type( EventAction.CREATE ) FormResponseEvent event )
    {
        queueFormResponse( event, IndexerAction.TASK_CREATE );
    }

    /**
     * Handle the change of a form response
     *
     * @param event
     *            the event of the form response
     */
    public void updatedFormResponse( @ObservesAsync @Type( EventAction.UPDATE ) FormResponseEvent event )
    {
        queueFormResponse( event, IndexerAction.TASK_MODIFY );
    }

    /**
     * Handle the deletion of a form response
     *
     * @param event
     *            the event of the form response
     */
    public void deletedFormResponse( @ObservesAsync @Type( EventAction.REMOVE ) FormResponseEvent event )
    {
        queueFormResponse( event, IndexerAction.TASK_DELETE );
    }

    /**
     * Add the action to the queue of plugin-solr. Several actions may wait for the same response: the incremental indexing does it once. An action is not
     * left out because another one waits, as the data of the waiting one may already have been read.
     *
     * @param event
     *            the event of the form response
     * @param nIdTask
     *            the task
     */
    private void queueFormResponse( FormResponseEvent event, int nIdTask )
    {
        // a disabled indexer never empties the queue
        if ( !SolrFormsIndexer.isIndexerEnabled( ) )
        {
            return;
        }

        try
        {
            SolrIndexerAction action = new SolrIndexerAction( );
            action.setIdDocument( String.valueOf( event.getFormResponseId( ) ) );
            action.setTypeResource( FormResponse.RESOURCE_TYPE );
            action.setIdTask( nIdTask );
            action.setIdPortlet( IndexationService.ALL_DOCUMENT );
            SolrIndexerActionHome.create( action, PluginService.getPlugin( SolrPlugin.PLUGIN_NAME ) );
            REPEATED_ERRORS.end( KEY_QUEUE );
        }
        catch( RuntimeException e )
        {
            REPEATED_ERRORS.errorWithoutMessages( KEY_QUEUE, "The form response " + event.getFormResponseId( )
                    + " is not queued: the Solr index keeps its previous state until its next change or the next full indexing", e );
        }
    }
}
