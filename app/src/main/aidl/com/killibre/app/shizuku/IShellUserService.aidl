package com.killibre.app.shizuku;

interface IShellUserService {
    void destroy() = 16777114;
    void exit() = 1;
    String execCommand(in String[] cmd) = 2;
}
