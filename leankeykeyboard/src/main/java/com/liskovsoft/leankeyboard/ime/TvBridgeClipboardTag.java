package com.liskovsoft.leankeyboard.ime;

/** Non-authenticating interoperability hint; never an authorization mechanism. */
final class TvBridgeClipboardTag {
    static final String LABEL="TV Bridge selection";
    static final String SELECTED="com.worphworph.tvbridge.USER_SELECTED_TEXT";
    static final String ID="com.worphworph.tvbridge.COPY_ID";
    static final String SENSITIVE="android.content.extra.IS_SENSITIVE";
    static String eligibleId(boolean editorAllowed,CharSequence label,boolean plainText,
                             boolean explicitSelection,boolean sensitive,String id,String alreadyImported){
        if(!editorAllowed||!LABEL.contentEquals(label==null?"":label)||!plainText
                ||!explicitSelection||sensitive||id==null||id.equals(alreadyImported))return null;
        return id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")?id:null;
    }
}
