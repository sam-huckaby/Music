package com.samhuckaby.music;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

final class NetworkMonitor implements AutoCloseable {
  interface Listener {
    void networkChanged(boolean connected);
  }

  private final ConnectivityManager manager;
  private final Listener listener;
  private final ConnectivityManager.NetworkCallback callback;

  NetworkMonitor(Context context, Listener listener) {
    this.manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    this.listener = listener;
    callback =
        new ConnectivityManager.NetworkCallback() {
          @Override
          public void onAvailable(Network network) {
            listener.networkChanged(true);
          }

          @Override
          public void onLost(Network network) {
            listener.networkChanged(connected(context));
          }

          @Override
          public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
            listener.networkChanged(connected(context));
          }
        };
    manager.registerDefaultNetworkCallback(callback);
    listener.networkChanged(connected(context));
  }

  static boolean connected(Context context) {
    ConnectivityManager manager =
        (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    Network network = manager.getActiveNetwork();
    if (network == null) return false;
    NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
    // A VPN can be the only reported transport even when it runs over Wi-Fi.
    return capabilities != null
        && (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
  }

  @Override
  public void close() {
    try {
      manager.unregisterNetworkCallback(callback);
    } catch (Exception ignored) {
    }
  }
}
