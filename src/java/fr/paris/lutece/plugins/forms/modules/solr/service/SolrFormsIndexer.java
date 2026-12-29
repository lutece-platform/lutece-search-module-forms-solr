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
package fr.paris.lutece.plugins.forms.modules.solr.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.commons.lang3.StringUtils;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.util.ClientUtils;
import fr.paris.lutece.plugins.forms.business.Form;
import fr.paris.lutece.plugins.forms.business.FormHome;
import fr.paris.lutece.plugins.forms.business.FormQuestionResponse;
import fr.paris.lutece.plugins.forms.business.FormQuestionResponseHome;
import fr.paris.lutece.plugins.forms.business.FormResponse;
import fr.paris.lutece.plugins.forms.business.FormResponseHome;
import fr.paris.lutece.plugins.forms.business.Question;
import fr.paris.lutece.plugins.forms.business.QuestionHome;
import fr.paris.lutece.plugins.forms.business.form.search.FormResponseSearchItem;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeCartography;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeCheckBox;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeDate;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeGeolocation;
import fr.paris.lutece.plugins.forms.service.entrytype.EntryTypeNumbering;
import fr.paris.lutece.plugins.forms.util.FormsResponseUtils;
import fr.paris.lutece.plugins.forms.util.LuceneUtils;
import fr.paris.lutece.plugins.genericattributes.business.FieldHome;
import fr.paris.lutece.plugins.genericattributes.business.Response;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.AbstractEntryTypeFile;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.AbstractEntryTypeGalleryImage;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.AbstractEntryTypeImage;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.EntryTypeServiceManager;
import fr.paris.lutece.plugins.genericattributes.service.entrytype.IEntryTypeService;
import fr.paris.lutece.plugins.search.solr.business.SolrServerService;
import fr.paris.lutece.plugins.search.solr.business.field.Field;
import fr.paris.lutece.plugins.search.solr.indexer.SolrIndexer;
import fr.paris.lutece.plugins.search.solr.indexer.SolrIndexerService;
import fr.paris.lutece.plugins.search.solr.indexer.SolrItem;
import fr.paris.lutece.plugins.search.solr.util.LuteceSolrRuntimeException;
import fr.paris.lutece.plugins.search.solr.util.SolrConstants;
import fr.paris.lutece.plugins.workflowcore.business.state.State;
import fr.paris.lutece.plugins.workflowcore.business.state.StateFilter;
import fr.paris.lutece.plugins.workflowcore.service.resource.IResourceWorkflowService;
import fr.paris.lutece.plugins.workflowcore.service.state.IStateService;
import fr.paris.lutece.portal.service.util.RepeatedErrorLog;
import fr.paris.lutece.portal.service.search.SearchItem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import fr.paris.lutece.portal.service.util.AppPropertiesService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * The Solr Response Forms indexer service for Solr.
 *
 */
@ApplicationScoped
public class SolrFormsIndexer implements SolrIndexer
{
    private static final Logger LOGGER = LogManager.getLogger( );
    private static final RepeatedErrorLog BATCH_ERRORS = new RepeatedErrorLog( LOGGER );
    private static final RepeatedErrorLog DOCUMENT_ERRORS = new RepeatedErrorLog( LOGGER );
    private static final String KEY_BATCH = "batch";
    private static final RepeatedErrorLog VALUE_ERRORS = new RepeatedErrorLog( LOGGER );
    private static final int TAILLE_LOT = AppPropertiesService.getPropertyInt( Utilities.PROPERTY_BATCH, 100 );
    private static final List<String> LIST_RESSOURCES_NAME = new ArrayList<>( );

    @Inject
    private Instance<IResourceWorkflowService> _resourceWorkflowServiceInstance;

    @Inject
    private Instance<IStateService> _stateServiceInstance;

    /**
     * Create Solr Response Form Indexer
     */
    private SolrFormsIndexer( )
    {
    }
    
    public static void initListResourceName( List<String> listResourceName ) 
    {
    	LIST_RESSOURCES_NAME.addAll( listResourceName );    	 
    }
    /**
     * {@inheritDoc}
     */
    @Override
    public String getName( )
    {
        return AppPropertiesService.getProperty( Utilities.FORMS_NAME );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDescription( )
    {
        return AppPropertiesService.getProperty( Utilities.FORMS_DESCRIPTION );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isEnable( )
    {
        return isIndexerEnabled( );
    }

    /**
     * Tells whether the site indexes the form responses in Solr
     *
     * @return true if the indexer is enabled in the properties
     */
    public static boolean isIndexerEnabled( )
    {
        return "true".equalsIgnoreCase( AppPropertiesService.getProperty( Utilities.PROPERTY_INDEXER_ENABLE ) );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getResourceUid( String strResourceId, String strResourceType )
    {
        StringBuilder stringBuilder = new StringBuilder( strResourceId );
        stringBuilder.append( "_" ).append( FormResponse.RESOURCE_TYPE );

        return stringBuilder.toString( );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> getResourcesName( )
    {
        return LIST_RESSOURCES_NAME;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getVersion( )
    {
        return AppPropertiesService.getProperty( Utilities.PROPERTY_INDEXER_VERSION,"1.0.0" );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Field> getAdditionalFields( )
    {
        // To be implemented later to add facets
        return new ArrayList<>( );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SolrItem> getDocuments( String idFormResponse )
    {
        final FormResponse formResponse = FormResponseHome.findByPrimaryKeyForIndex( Integer.parseInt( idFormResponse ) );

        // removed since its action was queued, draft or not published: it has no document
        if ( formResponse == null || !formResponse.isPublished( ) )
        {
            removeDocument( idFormResponse );
            return Collections.emptyList( );
        }

        Form form = FormHome.findByPrimaryKey( formResponse.getFormId( ) );
        State formResponseState = null;
        if ( _stateServiceInstance != null && _stateServiceInstance.isResolvable( ) )
        {
            formResponseState = _stateServiceInstance.get( ).findByResource( formResponse.getId( ), FormResponse.RESOURCE_TYPE, form.getIdWorkflow( ) );
        }
        formResponseState = getStateToIndex( formResponseState );
        SolrItem solrItem = null;
    	List<FormQuestionResponse> listFormsQuestionResponse= formResponse.getSteps( ).stream( ).flatMap( step -> step.getQuestions( ).stream( ) ).collect( Collectors.toList( ));
    	listFormsQuestionResponse.removeIf(fqr -> !fqr.getQuestion().isPublished());
    	try
        {
        	solrItem = getSolrItem( formResponse, form, formResponseState,
            		listFormsQuestionResponse ,
        		    listFormsQuestionResponse.stream( ).filter(fqr -> fqr.getQuestion().getEntry()!= null && fqr.getQuestion().getEntry().getFields( ) != null ).flatMap(fqr -> fqr.getQuestion().getEntry().getFields( ).stream( ))
        		    .collect(Collectors.groupingBy( fr.paris.lutece.plugins.genericattributes.business.Field::getIdField )), formResponse.getRole(), formResponse.getGuid()
            );
        }
        catch( Exception e )
        {
            DOCUMENT_ERRORS.errorWithoutException( "document", Utilities.DOC_INDEXATION_ERROR + idFormResponse + ": " + RepeatedErrorLog.describe( e ), e );
            throw new LuteceSolrRuntimeException( RepeatedErrorLog.describe( e ), null );
        }

        return Arrays.asList( solrItem );
    }

    /**
     * The state written in the document of a form response. Without workflow, or before the response has a state, it is the empty one of the full indexing.
     *
     * @param state
     *            the state of the response, null when it has none
     * @return the state to index, never null
     */
    static State getStateToIndex( State state )
    {
        if ( state != null )
        {
            return state;
        }

        State emptyState = new State( );
        emptyState.setId( -1 );
        emptyState.setName( StringUtils.EMPTY );
        return emptyState;
    }

    /**
     * Removes the document of a form response from the index
     *
     * @param strIdFormResponse
     *            the id of the form response
     */
    private void removeDocument( String strIdFormResponse )
    {
        try
        {
            // the uid of the resource has the name of the webapp as a prefix, like during the indexation
            SolrServerService.getInstance( ).getSolrServer( ).deleteByQuery( SearchItem.FIELD_UID + ":" + ClientUtils.escapeQueryChars( SolrIndexerService.getWebAppName( ) )
                    + SolrConstants.CONSTANT_UNDERSCORE + getResourceUid( strIdFormResponse, FormResponse.RESOURCE_TYPE ) );
        }
        catch( SolrServerException | IOException e )
        {
            DOCUMENT_ERRORS.errorWithoutException( "delete", Utilities.DOC_DELETE_BY_QUERY_ERROR + strIdFormResponse + ": " + RepeatedErrorLog.describe( e ), e );
            throw new LuteceSolrRuntimeException( RepeatedErrorLog.describe( e ), null );
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> indexDocuments( )
    {
        List<String> errors = new ArrayList<>( );
        final List<Integer> listFormResponsesId = FormResponseHome.selectAllFormResponsesId( );
        final List<State> listState = ( _stateServiceInstance != null && _stateServiceInstance.isResolvable( ) && _resourceWorkflowServiceInstance != null ) ? _stateServiceInstance.get( ).getListStateByFilter( new StateFilter( ) )
                : new ArrayList<>( );
        State defaultFormResponseState = new State( );
        defaultFormResponseState.setId( -1 );
        defaultFormResponseState.setName( StringUtils.EMPTY );

        IntStream.range( 0, ( listFormResponsesId.size( ) + TAILLE_LOT - 1 ) / TAILLE_LOT )
                .mapToObj( i -> listFormResponsesId.subList( i * TAILLE_LOT, Math.min( listFormResponsesId.size( ), ( i + 1 ) * TAILLE_LOT ) ) )
                .forEach( batch -> {
                    try
                    {

                        indexingByBatch( batch, listState, FormHome.getFormList( ), defaultFormResponseState );

                    }
                    catch( IOException | RuntimeException e )
                    {
                        // the message may quote an answer: neither the log nor the indexing screen gives it; the next batches are indexed
                        String strError = "The form responses " + batch.get( 0 ) + " to " + batch.get( batch.size( ) - 1 ) + " (" + batch.size( )
                                + ") could not be indexed in Solr: " + RepeatedErrorLog.describe( e );
                        BATCH_ERRORS.errorWithoutMessages( KEY_BATCH, strError, e );
                        errors.add( strError );
                    }
                } );

        if ( errors.isEmpty( ) )
        {
            BATCH_ERRORS.end( KEY_BATCH );
        }
        return errors;
    }

    /**
     * Indexing Form Responses by batch
     * 
     * @param FormResponsesIdBatch
     *            the list of Form Responses Id
     * @param listState
     *            the list of all workflow State
     * @param lisForms
     *            the form list
     * @param defaultFormResponseState
     *            the default Form ResponseState
     * @throws IOException
     *             the IOException
     */
    private void indexingByBatch( List<Integer> formResponsesIdBatch, final List<State> listState, final List<Form> listForms,
            final State defaultFormResponseState ) throws IOException
    {
        Map<Integer, Integer> mapIdState = new HashMap<>( );
        // we filter the formResponse on the status to index only the published formsResponse
    	List<FormResponse> listFormResponse= FormResponseHome.getFormResponseUncompleteByPrimaryKeyList( formResponsesIdBatch )
  				.stream().filter(FormResponse::isPublished).collect(Collectors.toList( ));    	
        List<Integer>  formResponseIdList= listFormResponse.stream().map( FormResponse::getId ).collect(Collectors.toList( ));

        if ( _resourceWorkflowServiceInstance != null && _resourceWorkflowServiceInstance.isResolvable( ) )
        {

            listForms.forEach( form -> mapIdState.putAll( _resourceWorkflowServiceInstance.get( ).getListIdStateByListId( formResponseIdList, form.getIdWorkflow( ),
                    FormResponse.RESOURCE_TYPE, form.getId( ) ) ) );
        }
        List<FormQuestionResponse> listFormQuestionResponse =FormQuestionResponseHome.getFormQuestionResponseListByFormResponseList( formResponseIdList );
       
        Set<Integer> listIdEntry =new HashSet<>();
        listFormQuestionResponse.forEach( fqr -> {
        	listIdEntry.add(fqr.getQuestion().getIdEntry( ));
        	fqr.getEntryResponse( ).forEach( rsp -> listIdEntry.add( rsp.getEntry().getIdEntry( )));
        
        });
        SolrIndexerService
                .write( getSolrItems( FormResponseHome.getFormResponseUncompleteByPrimaryKeyList( formResponseIdList ),
                		formResponseIdList.stream( )
                                .collect( Collectors.toMap( formResponseId -> formResponseId, formResponseId -> listState.stream( )
                                        .filter( state -> ( mapIdState.get( formResponseId ) != null && state.getId( ) == mapIdState.get( formResponseId ) ) )
                                        .findAny( ).orElse( defaultFormResponseState ) ) ),
                        listForms.stream( ).collect( Collectors.toMap( Form::getId, Function.identity( ) ) ),
                        listFormQuestionResponse.stream( )
                                .collect( Collectors.groupingBy( FormQuestionResponse::getIdFormResponse ) ),
                        QuestionHome.findByPrimaryKeyList( listFormQuestionResponse.stream( )
                           		.map( reponse ->  reponse.getQuestion().getId( ) )
                           		.distinct( ).collect(Collectors.toList( ))).stream().collect(Collectors.toMap( Question::getId, Function.identity( ) )),
                        FieldHome.getFieldListByListIdEntry(new ArrayList<>( listIdEntry ))
                		
                		) );
    }

    /**
     * Builds a documents which will be used by solr during the indexing of the form responses
     *
     * @param listFormResponse
     *            the form responses list
     * @param mapResourceState
     *            the resource state list grouping by FormResponseId: Map<FormResponseId, State>
     * @param mapFom
     *            the form list grouping by form Id: Map<FormId, Form>
     * @param mapFormQuestionResponse
     *            the Form Question Responses list grouping byFormResponseId: Map<FormResponseId, List<FormQuestionResponse>>
     * @param mapQuestions
     * 				the question form map
     * @param mapFields
     *            the Field list grouping by Field Id: Map<FieldId, Field>
   
     * @return collection of SolrItem
     */
   
    private Collection<SolrItem> getSolrItems( List<FormResponse> listFormResponse, Map<Integer, State> mapResourceState, Map<Integer, Form> mapFom,
            Map<Integer, List<FormQuestionResponse>> mapFormQuestionResponse, Map< Integer,Question > mapQuestions, 
            List<fr.paris.lutece.plugins.genericattributes.business.Field> listFields)
    {
        Collection<SolrItem> solrItemList = new ArrayList<>( );
        for ( FormResponse formResponse : listFormResponse )
        {
        	List<FormQuestionResponse> formQuestionResponseList= new ArrayList<>() ;
        	for( FormQuestionResponse fqr: mapFormQuestionResponse.get( formResponse.getId( ) ))
        	{	
	        	 fqr.setQuestion(mapQuestions.get(fqr.getQuestion().getId( )));  
        		 listFields.forEach( field ->
        		 {
        			 if( field.getParentEntry().getIdEntry() == fqr.getQuestion().getIdEntry( ) && IEntryTypeService.FIELD_PUBLISHED.equals( field.getCode() ) && "true".equals( field.getValue() )) {
        				 
        				 formQuestionResponseList.add(fqr);
        	        	 return; 
        			 }
        		 }
        				 
        		);  
        	}
        	solrItemList.add( getSolrItem( formResponse, mapFom.get( formResponse.getFormId( ) ), mapResourceState.get( formResponse.getId( ) ), formQuestionResponseList,
        			listFields.stream().collect(Collectors.groupingBy( fr.paris.lutece.plugins.genericattributes.business.Field::getIdField  ) ), formResponse.getRole( ), formResponse.getGuid( )
        	));
        }
        return solrItemList;
    }

    /**
     * Builds a document which will be used by solr during the indexing of the form responses
     * 
     * @param formResponse
     *            the form reponse
     * @param form
     *            the form
     * @param formResponseState
     *            the form Response State
     * @param formQuestionResponseList
     *            the form Question Response List
     * @param mapFields
     *            the Field list grouping by Field Id: Map<FieldId, Field>
     * @param strRole
     * 			the role of the user
     * @param strGuid
     * 			the guid of the user
     * @return the SolrItem builded
     */
    private SolrItem getSolrItem( FormResponse formResponse, Form form, State formResponseState, List<FormQuestionResponse> formQuestionResponseList, 
    		Map<Integer, List<fr.paris.lutece.plugins.genericattributes.business.Field>> mapFields, String strRole, String strGuid )
    {
        SolrItem solrItem = initSolrItem( formResponse, form, formResponseState, formQuestionResponseList );
        // --- form response entry code / fields
        Set<String> setFieldNameBuilderUsed = new HashSet<>( );
        IEntryTypeService typerService = null;
       for ( FormQuestionResponse formQuestionResponse : formQuestionResponseList )
        {
            for ( Response response : formQuestionResponse.getEntryResponse( ) )
            {
                typerService = EntryTypeServiceManager.getEntryTypeService( response.getEntry( ) );
                if( typerService instanceof EntryTypeGeolocation ) {
                	
                	addDynamicFieldGeoloc( formQuestionResponse.getEntryResponse( ), mapFields ,solrItem, formQuestionResponse.getQuestion( ).getId( ), formQuestionResponse.getQuestion( ).getCode( ), setFieldNameBuilderUsed);
                	break;
                }
                if( typerService instanceof EntryTypeCartography ) {
                	
                	addDynamicFieldCartography( formQuestionResponse.getEntryResponse( ), mapFields ,solrItem,formQuestionResponse.getQuestion( ).getCode( ), setFieldNameBuilderUsed, strRole, strGuid);
                	break;
                }
                // add the Response Value to solrItem
                addResponseValue( solrItem, formQuestionResponse.getQuestion( ).getId( ), formQuestionResponse.getQuestion( ).getCode( ), typerService, response, formResponse.getId( ),
                        setFieldNameBuilderUsed, formQuestionResponse.getId( ));
            }
        }
        return solrItem;
    }

    /**
     * initiate the build of an document which will be used by solr during the indexing of the form responses
     * 
     * @param formResponse
     *            the form reponse
     * @param form
     *            the form
     * @param formResponseState
     *            the form Response State
     * @param formQuestionResponseList
     *            the form Question Response List
     * @return the SolrItem builded
     */
    private SolrItem initSolrItem( FormResponse formResponse, Form form, State formResponseState, List<FormQuestionResponse> formQuestionResponseList )
    {
        // make a new, empty SolrItem
        SolrItem solrItem = new SolrItem( );
        String nIdFormResponse = String.valueOf(formResponse.getId( ));
        solrItem.setIdResource(  nIdFormResponse );
        solrItem.setSite( SolrIndexerService.getWebAppName( ) );
        solrItem.setRole( Utilities.SHORT_ROLE_FORMS );
        solrItem.setType( FormResponse.RESOURCE_TYPE + "_" +form.getId( ) );
        solrItem.setUid( getResourceUid(  nIdFormResponse, FormResponse.RESOURCE_TYPE) );
        solrItem.setTitle( Utilities.SHORT_ROLE_FORMS + " #" + nIdFormResponse );
        solrItem.setDate( formResponse.getCreation( ) );
        solrItem.setUrl( "jsp/site/Portal.jsp?page=formsResponse&id_response="+nIdFormResponse );

        // --- form response identifier
        solrItem.addDynamicField( FormResponseSearchItem.FIELD_ID_FORM_RESPONSE, Long.valueOf( nIdFormResponse ) );

        // --- field contents
        solrItem.setContent( getContentToIndex( formQuestionResponseList ) );

        // --- form title
        solrItem.addDynamicFieldNotAnalysed( FormResponseSearchItem.FIELD_FORM_TITLE, form.getTitle( ) );

        // --- id form
        solrItem.addDynamicField( FormResponseSearchItem.FIELD_ID_FORM, Long.valueOf( form.getId( ) ) );

        // --- form response date create
        solrItem.addDynamicField( FormResponseSearchItem.FIELD_DATE_CREATION, formResponse.getCreation( ).getTime( ) );

        // --- form response date closure
        solrItem.addDynamicField( FormResponseSearchItem.FIELD_DATE_UPDATE, formResponse.getUpdate( ).getTime( ) );

        // --- id form response workflow state
        solrItem.addDynamicField( FormResponseSearchItem.FIELD_ID_WORKFLOW_STATE, Long.valueOf( formResponseState.getId( ) ) );

        // --- form response workflow state title
        solrItem.addDynamicFieldNotAnalysed( FormResponseSearchItem.FIELD_TITLE_WORKFLOW_STATE, formResponseState.getName( ) );

        return solrItem;
    }

    /**
     * Add Response Value from question reponse to solrItem object
     * 
     * @param solrItem
     *            the solrItem object
     * @param nIdQuestion
     *            the id of the question
     * @param codeQuestion
     *            the Question code
     * @param entryTypeService
     *            the EntryTypeService
     * @param response
     *            the Response
     * @param formResponseId
     *            the form Response Id
     * @param setFieldNameBuilderUsed
     */
    private void addResponseValue( SolrItem solrItem, int nIdQuestion, String codeQuestion, IEntryTypeService entryTypeService, Response response, int formResponseId,
            Set<String> setFieldNameBuilderUsed, int nIdFormQuestionResponse )
    {

  
            StringBuilder fieldNameBuilder = new StringBuilder( LuceneUtils.createLuceneEntryKey( codeQuestion, response.getIterationNumber( ) ) );
            if ( !setFieldNameBuilderUsed.contains( fieldNameBuilder.toString( ) ) || ( entryTypeService instanceof EntryTypeCheckBox ) )
            {
                setFieldNameBuilderUsed.add( fieldNameBuilder.toString( ) );
                addResponseValueByType( solrItem, nIdQuestion, codeQuestion, entryTypeService, response, fieldNameBuilder,  nIdFormQuestionResponse );
            }
            else
            {
                LOGGER.error( " FieldNameBuilder {}  already used for formResponse.getId( )  {}  codeQuestion  {} response.getIdResponse( ) {}",
                        fieldNameBuilder.toString( ), formResponseId, codeQuestion, response.getIdResponse( ) );
            }
        
    }

    /**
     * Add Response Value By Type of the Entry to solrItem object
     * 
     * @param solrItem
     *            the SolrItem object
     * @param nIdQuestion
     *            the question id
     * @param codeQuestion
     *            the question code
     * @param entryTypeService
     *            the EntryTypeService
     * @param response
     *            the response
     * @param fieldNameBuilder
     *            the field Name
     */
    static void addResponseValueByType( SolrItem solrItem, int nIdQuestion, String codeQuestion, IEntryTypeService entryTypeService, Response response, StringBuilder fieldNameBuilder, int nIdFormQuestionResponse )
    {

        if ( entryTypeService instanceof EntryTypeDate )
        {

            Long lDate = toNumber( response.getResponseValue( ), nIdQuestion, codeQuestion, Long::valueOf );
            if ( lDate != null )
            {
                solrItem.addDynamicField( fieldNameBuilder.toString( ) + FormResponseSearchItem.FIELD_DATE_SUFFIX, lDate );
            }

        }
        else if ( entryTypeService instanceof EntryTypeNumbering )
        {

                Long lNumber = toNumber( response.getResponseValue( ), nIdQuestion, codeQuestion, Long::valueOf );
                if ( lNumber != null )
                {
                    solrItem.addDynamicField( fieldNameBuilder.append( FormResponseSearchItem.FIELD_INT_SUFFIX ).toString( ), lNumber );
                }

         }
         else if ( entryTypeService instanceof EntryTypeGeolocation )
         {
               // The built of the address is to be tested...!!!
                solrItem.addDynamicFieldGeoloc( fieldNameBuilder.toString( ), response.getResponseValue( ), fieldNameBuilder.toString( ) );

         }else if ( entryTypeService instanceof EntryTypeCheckBox  ) {
                	
                  List<String> dfListBox= (List<String>) solrItem.getDynamicFields().get( fieldNameBuilder.toString( ) + SolrItem.DYNAMIC_LIST_FIELD_SUFFIX );
                	
                	if( dfListBox != null ) 
                	{
                		dfListBox.add( response.getResponseValue( ) );
                	}
                	else
                	{
                		
                		dfListBox= new ArrayList< >( Arrays.asList( response.getResponseValue( )));
                	}
                	solrItem.addDynamicField( fieldNameBuilder.toString( ), dfListBox);
                	
         } 
         else if ( ( entryTypeService instanceof AbstractEntryTypeFile || entryTypeService instanceof AbstractEntryTypeImage 
                || entryTypeService instanceof AbstractEntryTypeGalleryImage ) )
                {
                	List<String> dfListUrlFile= (List<String>) solrItem.getDynamicFields().get( fieldNameBuilder.toString( ) + SolrItem.DYNAMIC_LIST_FIELD_SUFFIX );

                	if( dfListUrlFile != null ) 
                	{
                		dfListUrlFile.add( response.getResponseValue( ) );
                		
                		if( response.getFile() != null) {
                			dfListUrlFile.add( FormsResponseUtils.buildFileUrl(nIdFormQuestionResponse, response.getFile().getIdFile( )));
                		}
                	}
                	else
                	{
                		
                		dfListUrlFile= new ArrayList< >( Arrays.asList( FormsResponseUtils.buildFileUrl(nIdFormQuestionResponse, (response.getFile()!= null )?response.getFile().getIdFile( ):-1)));
                	}
                	solrItem.addDynamicField( fieldNameBuilder.toString( ), dfListUrlFile);
                }
          else
          {
                    solrItem.addDynamicField( fieldNameBuilder.toString( ), response.getResponseValue( ) );
          }
    }

    /**
     * Reads a number in an answer. An answer that is not a number is left out of the document, which is indexed with its other answers: the
     * log counts these answers by question and never gives them.
     *
     * @param strValue
     *            the answer, may be null
     * @param nIdQuestion
     *            the question id: two forms may use the same code
     * @param codeQuestion
     *            the question code
     * @param parser
     *            the conversion
     * @return the number, null when there is none
     */
    private static <T extends Number> T toNumber( String strValue, int nIdQuestion, String codeQuestion, Function<String, T> parser )
    {
        if ( StringUtils.isBlank( strValue ) )
        {
            return null;
        }
        try
        {
            return parser.apply( strValue );
        }
        catch( NumberFormatException e )
        {
            VALUE_ERRORS.warnWithoutException( String.valueOf( nIdQuestion ),
                    "Solr index of the forms: an answer to the question " + nIdQuestion + " (" + codeQuestion + ") is not a number, it is left out of the index", e );
            return null;
        }
    }

    /**
     * Concatenates the value of the specified field in this record
     * 
     * @param record
     *            the record to seek
     * @param listEntry
     *            the list of field to concatenate
     * @param plugin
     *            the plugin object
     * @return the builded content
     */
    private String getContentToIndex( List<FormQuestionResponse> listFormQuestionResponse )
    {

        StringBuilder sb = new StringBuilder( );
        for ( FormQuestionResponse questionResponse : listFormQuestionResponse )
        {
            for ( Response response : questionResponse.getEntryResponse( ) )
            {
                String responseString = EntryTypeServiceManager.getEntryTypeService( response.getEntry( ) ).getResponseValueForExport( response.getEntry( ),
                        null, response, null );
                if ( !StringUtils.isEmpty( responseString ) )
                {
                    sb.append( responseString );
                    sb.append( " " );
                }
            }
        }

        return sb.toString( );
    }
    /**
     * 
     * @param listResponse
     * 			  the list of Response
     * @param mapFields
     *            the Field list grouping by Field Id: Map<FieldId, Field>
     * @param solrItem
     * 			the solr item
     * @param codeQuestion
     * 			the question code
     * @param setFieldNameBuilderUsed
     * 			the 
     */
    private void addDynamicFieldGeoloc( List<Response> listResponse, 
    		Map<Integer,List<fr.paris.lutece.plugins.genericattributes.business.Field>> mapFields, 
    		SolrItem solrItem, int nIdQuestion, String codeQuestion, Set<String> setFieldNameBuilderUsed )
    {
    	Double x;
    	Double y;
    	String address;    	  
        for (Map.Entry<Integer, List<Response>> mapentry : listResponse.stream().collect(Collectors.groupingBy( Response::getIterationNumber )).entrySet()) {
       	 		x=null; y=null; address=null;
        		String fieldNameBuilder =  LuceneUtils.createLuceneEntryKey( codeQuestion,  mapentry.getKey( ) ) ;
        		if ( !setFieldNameBuilderUsed.contains( fieldNameBuilder ) )
                {
                     setFieldNameBuilderUsed.add( fieldNameBuilder );
                    for ( Response response : mapentry.getValue() )
     		        {     		        
     		            switch( mapFields.get(response.getField().getIdField( )).get(0).getValue( ) )
     		            {
     		                case IEntryTypeService.FIELD_ADDRESS:
     		                	address= response.getResponseValue( );
     		                    break;
     		
     		                case IEntryTypeService.FIELD_X:
     		                    x= toNumber( response.getResponseValue( ), nIdQuestion, codeQuestion, Double::valueOf );
     		                    break;
     		
     		                case IEntryTypeService.FIELD_Y:
     		                	y= toNumber( response.getResponseValue( ), nIdQuestion, codeQuestion, Double::valueOf );
     		                    break;
     		                default:
     		         
     		                	break;
     		            }
     		        }
     		        if( address != null && x != null && y != null && x != 0 && y != 0 ) {
     		        	
     		        	solrItem.addDynamicFieldGeoloc( fieldNameBuilder , address, x, y, FormResponse.RESOURCE_TYPE);
     		        }
                 
                 }
                 else
                 {
                     LOGGER.error( " FieldNameBuilder {} already used for codeQuestion {} ",
                             fieldNameBuilder, codeQuestion );
                 }
        }
         
       }
    
    /**
     * 
     * @param listResponse
     * 			  the list of Response
     * @param mapFields
     *            the Field list grouping by Field Id: Map<FieldId, Field>
     * @param solrItem
     * 			the solr item
     * @param codeQuestion
     * 			the question code
     * @param setFieldNameBuilderUsed
     * 			the 
     * @param strRole
     * 			the role of the user
     * @param strGuid
     * 			the guid of the user
     */
    private void addDynamicFieldCartography( List<Response> listResponse, 
    		Map<Integer,List<fr.paris.lutece.plugins.genericattributes.business.Field>> mapFields, 
    		SolrItem solrItem, String codeQuestion, Set<String> setFieldNameBuilderUsed, String strRole, String strGuid )
    {
    	String geojson;
    	String idlayer;
        for (Map.Entry<Integer, List<Response>> mapentry : listResponse.stream().collect(Collectors.groupingBy( Response::getIterationNumber )).entrySet()) {
       	 		geojson=null; idlayer=null;
        		String fieldNameBuilder =  LuceneUtils.createLuceneEntryKey( codeQuestion,  mapentry.getKey( ) ) ;
        		if ( !setFieldNameBuilderUsed.contains( fieldNameBuilder ) )
                {
                     setFieldNameBuilderUsed.add( fieldNameBuilder );
                    for ( Response response : mapentry.getValue() )
     		        {     		        
     		            switch( mapFields.get(response.getField().getIdField( )).get(0).getValue( ) )
     		            {
     		                case IEntryTypeService.FIELD_GEOJSON:
     		                	geojson= response.getResponseValue( );
     		                    break;
     		
     		                case IEntryTypeService.FIELD_ID_LAYER:
     		                    idlayer= response.getResponseValue( );
     		                    break;
     		               default:
     		     		         
    		                	break;
     		            }
     		        }
     		        if( geojson != null && idlayer != null ) {
     		        	solrItem.addDynamicFieldGeoloc(fieldNameBuilder, geojson, FormResponse.RESOURCE_TYPE);
     		        	solrItem.addDynamicField( FormResponseSearchItem.FIELD_DATA_LAYER, idlayer );
     		        	solrItem.addDynamicField( FormResponseSearchItem.FIELD_ROLE_USER, strRole );
     		        	solrItem.addDynamicField( FormResponseSearchItem.FIELD_GUID, strGuid );
     		        }
                 
                 }
                 else
                 {
                     LOGGER.error( " FieldNameBuilder {} already used for codeQuestion {} ",
                             fieldNameBuilder, codeQuestion );
                 }
        }
         
       }
}
