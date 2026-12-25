package com.liskovsoft.leankeyboard.backup;

import com.liskovsoft.leankeykeyboard.BuildConfig;

/** Dedicated installed TV OAuth client. Values identify the app, not the user. */
final class DriveAppClient {
    final String id,secret;
    private DriveAppClient(String id,String secret){this.id=id;this.secret=secret;}
    static DriveAppClient configured(){return from(BuildConfig.DRIVE_TV_CLIENT_ID,BuildConfig.DRIVE_TV_CLIENT_SECRET);}
    static DriveAppClient from(String id,String secret){
        if(id==null||!id.matches("[A-Za-z0-9_.-]{8,256}\\.apps\\.googleusercontent\\.com")||
           secret==null||!secret.matches("[A-Za-z0-9_.-]{8,256}"))return null;
        return new DriveAppClient(id,secret);
    }
}
