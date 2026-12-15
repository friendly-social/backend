# Metrics

Author: @y9san9

We need some engine for public and private metrics. Mainly to monitor for
unusual load, errors and other anomalies. To this moment (one year in) we had 0
bugs on backend. There were some undefined behaviors, but they were easily
caught and fixed. But no floating unexpected things that happens once in a
while. But eventually we will have such stuff and we need to be weaponized with
observability when that day comes.

I am not sure why anyone will want to implement something that will be only
accessible by me tho. But this engine should also report public data that can be
accessible by everyone at metrics.getfriend.ly (web dev is on me)
