package com.example.a20210207_checkmate2;

import android.os.AsyncTask;

import com.opencsv.CSVReader;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Date;


public class ReadGlucoseEntry extends AsyncTask<String, ArrayList<GlucoseEntry>, Void> {

    private ArrayList<GlucoseEntry> values = new ArrayList<GlucoseEntry>();
    public AsyncResponse delegate = null;

    public ReadGlucoseEntry(AsyncResponse delegate){
        this.delegate=delegate;
    }

    @Override
    protected Void doInBackground(String... params) {

        long tStart = android.os.SystemClock.elapsedRealtime();
        try {
            //create url object to point to the file location on internet
            URL url = new URL(params[0]);
            //make a request to server
            HttpURLConnection con = (HttpURLConnection) url.openConnection();
            con.setConnectTimeout(20000);
            con.setReadTimeout(60000);

            int status = con.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                // e.g. 401 with a wrong token - parsing the error body as CSV would only
                // end up as "no glucose data found".
                SpeedLog.note("NET", "Nightscout answered HTTP " + status);
                return null;
            }

            //get InputStream instance
            InputStream is = con.getInputStream();

            CSVReader reader = new CSVReader(new InputStreamReader(is));
            String[] nextLine;

            //Set Date Format
            Date date;
            int sgv;

            //read content of the file line by line
            while ((nextLine = reader.readNext()) != null) {
                if (nextLine.length < 5) {
                    continue; // header or error page instead of a reading
                }
                //Epoch to Java Date
                date = new Date(Long.parseLong(nextLine[1]));
                sgv = Integer.valueOf(nextLine[2]);
                if (sgv > 0) //Check if SGV is not zero
                    values.add(new GlucoseEntry(nextLine[0], date, sgv, nextLine[3], nextLine[4]));
            }
            reader.close();

        } catch (Exception e) {
            e.printStackTrace();
            //close dialog if error occurs
        }
        SpeedLog.note("NET", "HTTP + CSV parse done in "
                + (android.os.SystemClock.elapsedRealtime() - tStart) + " ms ("
                + values.size() + " entries parsed)");
        return null;
    }

    @Override
    protected void onPostExecute(Void result) {
        delegate.processFinish(values, true);
        //MainActivity.buildGraph(values);
    }

}
