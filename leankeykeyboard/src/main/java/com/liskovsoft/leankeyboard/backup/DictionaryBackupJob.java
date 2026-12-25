package com.liskovsoft.leankeyboard.backup;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.util.concurrent.atomic.AtomicBoolean;

/** Persisted, network-constrained periodic job. No boot polling, no keystroke scheduling. */
public final class DictionaryBackupJob extends JobService {
    private static final int JOB_ID=0x4d4c4442;
    private AtomicBoolean cancelled;
    private Thread worker;
    static boolean schedule(Context context){
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(scheduler==null)return false;
        JobInfo info=new JobInfo.Builder(JOB_ID,new ComponentName(context,DictionaryBackupJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
            .setPeriodic(24L*60L*60L*1000L).build();
        return scheduler.schedule(info)==JobScheduler.RESULT_SUCCESS;
    }
    static void cancel(Context context){
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if(scheduler!=null)scheduler.cancel(JOB_ID);
    }
    @Override public boolean onStartJob(JobParameters params){
        if(!DictionaryBackupRuntime.autoEnabled(this)||worker!=null)return false;
        AtomicBoolean stop=new AtomicBoolean(false);cancelled=stop;
        worker=new Thread(()->{
            try{DictionaryBackupRuntime.sync(getApplicationContext(),false,stop::get);}
            finally{
                new android.os.Handler(getMainLooper()).post(()->{
                    if(cancelled==stop){worker=null;cancelled=null;if(!stop.get())jobFinished(params,false);}
                });
            }
        },"MLeanDictionaryBackup");
        worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        if(cancelled!=null)cancelled.set(true);
        if(worker!=null)worker.interrupt();
        // No immediate retry: periodic job or explicit manual sync is enough.
        worker=null;cancelled=null;return false;
    }
}
