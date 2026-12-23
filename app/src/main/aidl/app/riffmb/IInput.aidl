package app.riffmb;
import app.riffmb.IEvents;
interface IInput {
    void destroy() = 16777114;
    void start(IEvents cb) = 1;
    void grab(boolean on) = 2;
    void touch(int action, int slot, float x, float y) = 3;
    String topApp() = 4;
    boolean alive(String pkg) = 5;
    boolean watchTasks() = 6;
}
